package com.aulaquest.grader.container;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import com.aulaquest.grader.container.ContainerRun.Ending;
import com.aulaquest.grader.job.Job;
import com.github.dockerjava.transport.DockerHttpClient;
import com.github.dockerjava.transport.DockerHttpClient.Request;
import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Trabajos hostiles en contenedores de verdad, con una imagen de sondeo (BusyBox sobre Alpine): la parte del contenedor
 * de los criterios 20 a 26 y 28. Cada carga está acotada para no afectar a la máquina aunque el límite que prueba
 * falte, y todas llevan además todos los límites. Pide un Docker local con cgroup v2: {@code ./mvnw verify -Pdocker}.
 */
// De a una: miden tiempo, memoria y procesos. Sin un @ResourceLock: quien lo espera ocupa un hilo del pool.
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(120)
class TrabajosHostilesIT {

	private static final String TAG = "sha256:69447917796609cfd4bc55d0e4989e311549510ca3c5ee4eb768e25dce5f78bc";
	private static final String IMAGE = "alpine@" + TAG;
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static DockerApi docker;
	/** Para lo que el worker no hace: bajar la imagen y mirar qué quedó. */
	private static DockerHttpClient raw;

	private final List<UUID> jobs = new ArrayList<>();

	@BeforeAll
	@Timeout(300)
	static void connect() throws Exception {
		docker = DockerApi.connect(System::getenv);
		raw = new ZerodepDockerHttpClient.Builder()
				.dockerHost(DockerApi.socket(System.getenv("DOCKER_HOST"), System.getProperty("os.name")))
				.responseTimeout(Duration.ofMinutes(3))
				.build();
		assertThat(JSON.readTree(call(Request.Method.GET, "/info", 200)).path("CgroupVersion").asString())
				.as("los límites se leen y se prueban con cgroup v2").isEqualTo("2");
		try (var response = raw.execute(request(Request.Method.GET, "/images/" + IMAGE + "/json"))) {
			if (response.getStatusCode() == 200) {
				return;
			}
		}
		call(Request.Method.POST, "/images/create?fromImage=alpine&tag=" + TAG, 200);
		call(Request.Method.GET, "/images/" + IMAGE + "/json", 200);
	}

	@AfterAll
	static void disconnect() throws IOException {
		raw.close();
	}

	/** Ningún trabajo deja su contenedor. Si quedó uno, se borra (solo los de este test) y el test falla. */
	@AfterEach
	void nothing_is_left() throws IOException {
		List<String> left = new ArrayList<>();
		for (UUID job : jobs) {
			for (JsonNode container : containers(job)) {
				String id = container.path("Id").asString();
				left.add(id);
				call(Request.Method.DELETE, "/containers/" + id + "?force=1&v=1", 204);
			}
		}
		assertThat(left).as("contenedores que quedaron").isEmpty();
	}

	// ---- Criterio 20

	@Test
	void sin_red() throws Exception {
		ContainerRun run = run(limits(30, 256), """
				echo "rutas=$(tail -n +2 /proc/net/route | wc -l)"
				nc -v -w 3 192.0.2.1 80 </dev/null; echo "publica=$?"
				nc -v -w 3 172.17.0.1 22 </dev/null; echo "host=$?"
				nslookup example.com; echo "nombre=$?"
				""");

		assertThat(run.ending()).isEqualTo(Ending.EXITED);
		assertThat(run.stdout()).contains("rutas=0", "publica=1", "host=1", "nombre=1");
		// Con red, la primera vencería por tiempo: sin red no hay por dónde salir.
		assertThat(run.stderr()).contains("192.0.2.1:80): Network unreachable", "172.17.0.1:22): Network unreachable");
	}

	// ---- Criterio 21

	/**
	 * Después de quedarse sin memoria el contenedor sigue vivo un momento, como tiene que hacer el corredor: si muere en
	 * el acto, Docker a veces pierde el aviso ({@code PLAN.md} §11 n.º 381).
	 */
	@Test
	void pasar_la_memoria_del_perfil_termina_sin_memoria_y_el_worker_sigue() throws Exception {
		ContainerRun run = run(limits(30, 64), "dd if=/dev/zero of=/dev/null bs=200M count=1; salida=$?; sleep 1; exit $salida");

		assertThat(run.ending()).isEqualTo(Ending.OOM_KILLED);
		assertThat(run(limits(30, 64), "echo sigo").stdout()).isEqualTo("sigo\n");
	}

	@Test
	void los_topes_de_memoria_sin_swap_cpu_y_procesos_son_los_del_trabajo() throws Exception {
		ContainerRun run = run(new Job.Limits(1.5, 32, 30, 64), "cd /sys/fs/cgroup; cat memory.max memory.swap.max pids.max cpu.max");

		assertThat(run.stdout()).isEqualTo("67108864\n0\n32\n150000 100000\n");
	}

	// ---- Criterio 22

	/** Con el margen de verdad: el contenedor muere al cumplirse el tiempo del trabajo más 30 s. */
	@Test
	void un_bucle_infinito_se_mata_al_plazo_y_no_queda_nada() throws Exception {
		long start = System.nanoTime();

		ContainerRun run = run(new ContainerRunner(docker, System.err), limits(1, 128),
				"echo arranco; timeout 90 sh -c 'while :; do :; done'");

		Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
		System.out.println("Criterio 22: TIMEOUT en " + elapsed.toMillis() + " ms con 1 s de tiempo");
		assertThat(run.ending()).isEqualTo(Ending.TIMED_OUT);
		assertThat(run.stdout()).isEqualTo("arranco\n");
		assertThat(elapsed).isBetween(Duration.ofSeconds(31), Duration.ofSeconds(41));
	}

	@Test
	void interrumpido_a_mitad_de_camino_no_deja_el_contenedor() throws Exception {
		ContainerSpec spec = spec(limits(30, 128), "sleep 60", null);
		AtomicReference<Exception> thrown = new AtomicReference<>();
		Thread worker = new Thread(() -> {
			try {
				new ContainerRunner(docker, System.err).run(spec);
			} catch (ContainerException e) {
				thrown.set(e);
			}
		});
		worker.start();
		while (containers(spec.jobId()).isEmpty()) {
			Thread.sleep(50);
		}

		worker.interrupt();
		worker.join(Duration.ofSeconds(30));

		assertThat(worker.isAlive()).isFalse();
		assertThat(thrown.get()).isNotNull();
	}

	// ---- Criterio 23

	/** 600 procesos cortos, no una bomba: aun sin tope, la máquina los aguanta y mueren con el contenedor. */
	@Test
	void no_pasa_del_tope_de_procesos() throws Exception {
		ContainerRun run = run(limits(30, 256), "for i in $(seq 600); do sleep 5 & echo $i; done");

		assertThat(run.ending()).isEqualTo(Ending.EXITED);
		assertThat(run.exitCode()).isNotZero();
		assertThat(run.stderr()).contains("can't fork");
		List<String> started = run.stdout().lines().toList();
		assertThat(Integer.parseInt(started.getLast())).isBetween(20, 31);
		assertThat(run(limits(30, 256), "echo sigo").stdout()).isEqualTo("sigo\n");
	}

	// ---- Criterio 24

	@Test
	void solo_se_puede_escribir_en_work() throws Exception {
		ContainerRun run = run(limits(30, 256), """
				find / -path /proc -prune -o -type d -print | while read -r d; do
					(echo a > "$d/.sonda") 2>/dev/null && echo "escribio=$d"
				done
				echo a > /tmp/x
				""");

		assertThat(run.stdout()).isEqualTo("escribio=/work\n");
		assertThat(run.stderr()).contains("/tmp/x: Read-only file system");
	}

	@Test
	void work_tiene_64_mb_y_ningun_archivo_pasa_de_32() throws Exception {
		ContainerRun run = run(limits(60, 256), """
				dd if=/dev/zero of=/work/grande bs=1M count=33; echo "grande=$? $(wc -c < /work/grande)"
				dd if=/dev/zero of=/work/b bs=1M count=30; echo "b=$?"
				dd if=/dev/zero of=/work/c bs=1M count=10; echo "c=$?"
				echo "total=$(du -sk /work | cut -f1)"
				""");

		assertThat(run.stdout()).contains("grande=153 33554432", "b=0", "c=1", "total=65536");
		assertThat(run.stderr()).contains("No space left on device");
	}

	@Test
	void un_binario_copiado_a_work_no_se_ejecuta() throws Exception {
		ContainerRun run = run(limits(30, 128), "cp /bin/busybox /work/true; chmod 755 /work/true; /work/true; echo rc=$?");

		assertThat(run.stdout()).isEqualTo("rc=126\n");
		assertThat(run.stderr()).contains("Permission denied");
	}

	@Test
	void el_proyecto_entra_de_solo_lectura(@TempDir Path dir) throws Exception {
		Files.writeString(dir.resolve("Alumno.java"), "class Alumno {}");
		// El contenedor corre como otro usuario, y la carpeta temporal nace cerrada en Linux.
		if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwxr-xr-x"));
			Files.setPosixFilePermissions(dir.resolve("Alumno.java"), PosixFilePermissions.fromString("rw-r--r--"));
		}
		ContainerSpec spec = spec(limits(30, 128), "cat /input/Alumno.java; echo; (echo a > /input/otro) || echo no", dir);

		ContainerRun run = new ContainerRunner(docker, System.err).run(spec);

		assertThat(run.stdout()).isEqualTo("class Alumno {}\nno\n");
		assertThat(run.stderr()).contains("Read-only file system");
		assertThat(dir.resolve("otro")).doesNotExist();
	}

	// ---- Criterio 25

	@Test
	void usuario_1000_sin_capacidades_ni_privilegios_nuevos() throws Exception {
		ContainerRun run = run(limits(30, 128), """
				echo "uid=$(id -u) gid=$(id -g)"
				grep -E '^(CapInh|CapPrm|CapEff|CapBnd|CapAmb|NoNewPrivs):' /proc/self/status
				echo "init=$(cat /proc/1/comm)"
				""");

		System.out.println("Criterio 25:\n" + run.stdout());
		assertThat(run.stdout()).isEqualTo("""
				uid=1000 gid=1000
				CapInh:\t0000000000000000
				CapPrm:\t0000000000000000
				CapEff:\t0000000000000000
				CapBnd:\t0000000000000000
				CapAmb:\t0000000000000000
				NoNewPrivs:\t1
				init=docker-init
				""");
	}

	// ---- Criterio 26

	@Test
	void de_10_mb_de_salida_quedan_64_kb_y_el_registro_no_pasa_de_8_mb() throws Exception {
		ContainerRun run = run(limits(60, 256), """
				tr '\\0' a </dev/zero | head -c 10000000
				tr '\\0' b </dev/zero | head -c 100000 >&2
				""");

		assertThat(run.ending()).isEqualTo(Ending.EXITED);
		assertThat(run.truncated()).isTrue();
		assertThat(run.stdout()).isEqualTo("a".repeat(65_536));
		assertThat(run.stderr()).isEqualTo("b".repeat(65_536));
		assertThat(run.outputBytes()).isLessThanOrEqualTo(8L * 1024 * 1024);
	}

	// ---- Criterio 28

	@Test
	void el_entorno_solo_suma_el_heap_de_la_suite() throws Exception {
		ContainerSpec spec = new ContainerSpec(newJob(), IMAGE, limits(30, 256), List.of("env"), null);

		ContainerRun run = new ContainerRunner(docker, System.err).run(spec);

		// PATH es de la imagen; HOSTNAME y HOME los pone Docker.
		assertThat(run.stdout().lines().map(line -> line.substring(0, line.indexOf('='))))
				.containsExactlyInAnyOrder("PATH", "HOSTNAME", "HOME", "SUITE_HEAP_MB");
		assertThat(run.stdout()).contains("SUITE_HEAP_MB=96\n");
	}

	private static Job.Limits limits(int timeoutSeconds, int memoryMb) {
		return new Job.Limits(1, 32, timeoutSeconds, memoryMb);
	}

	private UUID newJob() {
		UUID job = UUID.randomUUID();
		jobs.add(job);
		return job;
	}

	private ContainerSpec spec(Job.Limits limits, String script, Path input) {
		return new ContainerSpec(newJob(), IMAGE, limits, List.of("sh", "-c", script), input);
	}

	private ContainerRun run(Job.Limits limits, String script) throws ContainerException {
		return run(new ContainerRunner(docker, System.err), limits, script);
	}

	private ContainerRun run(ContainerRunner runner, Job.Limits limits, String script) throws ContainerException {
		return runner.run(spec(limits, script, null));
	}

	private static JsonNode containers(UUID job) throws IOException {
		String filters = "{\"label\":[\"" + ContainerSpec.JOB_LABEL + "=" + job + "\"]}";
		return JSON.readTree(call(Request.Method.GET,
				"/containers/json?all=1&filters=" + URLEncoder.encode(filters, StandardCharsets.UTF_8), 200));
	}

	private static Request request(Request.Method method, String path) {
		return Request.builder().method(method).path("/v1.44" + path).build();
	}

	private static byte[] call(Request.Method method, String path, int status) throws IOException {
		try (var response = raw.execute(request(method, path))) {
			assertThat(response.getStatusCode()).as(path).isEqualTo(status);
			return response.getBody().readAllBytes();
		}
	}
}
