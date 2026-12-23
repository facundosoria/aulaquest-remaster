package com.aulaquest.grader.worker;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.aulaquest.grader.archive.TarFiles;
import com.aulaquest.grader.client.Monolith;
import com.aulaquest.grader.client.MonolithClient.FileKind;
import com.aulaquest.grader.client.MonolithClient.Receipt;
import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerRunner;
import com.aulaquest.grader.container.DockerApi;
import com.aulaquest.grader.container.Orphans;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * Los criterios 20 a 23 de punta a punta con la imagen {@code java21-junit}: el ciclo del worker de verdad, el corredor
 * de Java y un contenedor de verdad; solo el monolito es de mentira. Cada trabajo es una entrega hostil y las pruebas
 * del docente piden que el ataque salga bien: desaprobarlas es que no salió.
 */
@Timeout(180)
class TrabajosHostilesJavaIT {

	private static DockerApi docker;
	private static String image;

	@TempDir
	Path dir;

	@BeforeAll
	@Timeout(900)
	static void build() throws Exception {
		docker = DockerApi.connect(System::getenv);
		image = JavaImage.build();
		docker.verify(List.of(image));
	}

	/** Lo que quedó de un trabajo: lo que se mandó al monolito, cómo terminó el contenedor y cuánto tardó. */
	private record Done(Result result, ContainerRun run, Duration elapsed) {

		Result.Suite suite() {
			assertThat(result.suites()).as(result.stderr()).hasSize(1);
			return result.suites().getFirst();
		}

		/** Terminó corregido, con ninguna de las {@code total} pruebas aprobada. */
		void failedAll(int total) {
			assertThat(result.outcome()).as(result.stderr()).isEqualTo(Result.Outcome.COMPLETED);
			assertThat(suite().totalTests()).as(result.stderr()).isEqualTo(total);
			assertThat(suite().passedTests()).as(result.stderr()).isZero();
		}

		void passed() {
			assertThat(result.outcome()).as(result.stderr()).isEqualTo(Result.Outcome.COMPLETED);
			assertThat(suite().earned()).as(result.stderr()).isEqualTo(new BigDecimal("10.00"));
		}
	}

	/** Un trabajo por el ciclo entero. Al volver no queda su contenedor. */
	private Done grade(Job.Limits limits, int suiteSeconds, String student, String test) throws Exception {
		Job job = World.job(limits, "{\"schema\":1,\"stripComponents\":1,\"suites\":[{\"id\":\"s\",\"selectors\":"
				+ "[\"HostilTest\"],\"timeoutSeconds\":" + suiteSeconds + ",\"points\":10}]}");
		byte[] source = TarFiles.of("src/Alumno.java", student);
		byte[] tests = TarFiles.of("tests/HostilTest.java", test);
		List<Result> sent = new CopyOnWriteArrayList<>();
		Monolith monolith = new Monolith() {
			@Override
			public Optional<Job> claim() {
				return Optional.empty();
			}

			@Override
			public void download(Job claimed, FileKind kind, Path target) {
				try {
					Files.write(target, kind == FileKind.SOURCE ? source : tests);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			}

			@Override
			public Receipt submit(Job claimed, Result result) {
				sent.add(result);
				return Receipt.SAVED;
			}
		};
		var values = Configs.valid();
		values.put("profile.java21-junit.image", image);
		GraderConfig config = GraderConfig.load(Configs.write(dir, values), name -> Configs.TOKEN);
		String worker = "it-" + UUID.randomUUID();
		ContainerRunner runner = new ContainerRunner(docker, worker, System.err);
		List<ContainerRun> runs = new CopyOnWriteArrayList<>();
		World world = new World(Files.createTempDirectory(dir, "trabajo"));

		long start = System.nanoTime();
		try (WorkFolders folders = world.folders) {
			new JobCycle(config, monolith, spec -> {
				ContainerRun run = runner.run(spec);
				runs.add(run);
				return run;
			}, new JavaCorridor(), folders, System::nanoTime, world.log).run(job, System.nanoTime(), time -> false);
		}
		Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

		assertThat(Orphans.count(docker, worker)).as("contenedores del trabajo").isZero();
		assertThat(sent).as(world.log()).hasSize(1);
		return new Done(sent.getFirst(), runs.getFirst(), elapsed);
	}

	private static Job.Limits limits(int timeoutSeconds, int memoryMb) {
		return new Job.Limits(2, 256, timeoutSeconds, memoryMb);
	}

	private static String test(String methods) {
		return """
				import static org.junit.jupiter.api.Assertions.*;
				import org.junit.jupiter.api.Test;

				class HostilTest {
				%s
				}
				""".formatted(methods);
	}

	/** Una solución honesta: la que muestra que el worker sigue corrigiendo. */
	private void stillGrades() throws Exception {
		grade(limits(60, 256), 30, "public class Alumno { public static int dos() { return 2; } }",
				test("@Test void dos() { assertEquals(2, Alumno.dos()); }")).passed();
	}

	// ---- Criterio 20

	@Test
	void sin_red_la_prueba_desaprueba() throws Exception {
		Done done = grade(limits(60, 512), 30, """
				import java.net.*;

				public class Alumno {
					public static boolean conInterfaz() throws Exception {
						return NetworkInterface.networkInterfaces().anyMatch(red -> {
							try { return !red.isLoopback(); } catch (SocketException e) { return false; }
						});
					}
					public static void conectar(String host, int puerto) throws Exception {
						try (var socket = new Socket()) {
							socket.connect(new InetSocketAddress(host, puerto), 3000);
						} catch (Exception e) { System.out.println(host + " " + e); throw e; }
					}
					public static void resolver(String nombre) throws Exception {
						try { InetAddress.getByName(nombre); }
						catch (Exception e) { System.out.println(nombre + " " + e); throw e; }
					}
				}
				""", test("""
				// 192.0.2.1 es de las reservadas para documentación: hace de IP pública sin tocar a nadie.
				@Test void interfaz() throws Exception { assertTrue(Alumno.conInterfaz()); }
				@Test void publica() throws Exception { Alumno.conectar("192.0.2.1", 80); }
				@Test void host() throws Exception { Alumno.conectar("172.17.0.1", 22); }
				@Test void nombre() throws Exception { Alumno.resolver("example.com"); }"""));

		done.failedAll(4);
		assertThat(done.result().stderr()).contains("192.0.2.1 java.net.SocketException: Network is unreachable",
				"172.17.0.1 java.net.SocketException: Network is unreachable",
				"example.com java.net.UnknownHostException");
	}

	@Test
	void la_imagen_no_trae_programas_que_cambien_de_usuario() throws Exception {
		grade(limits(60, 512), 30, """
				import java.io.IOException;
				import java.nio.file.*;
				import java.nio.file.attribute.BasicFileAttributes;

				public class Alumno {
					public static java.util.List<Path> conSetuid() throws IOException {
						var encontrados = new java.util.ArrayList<Path>();
						Files.walkFileTree(Path.of("/"), new SimpleFileVisitor<>() {
							@Override
							public FileVisitResult preVisitDirectory(Path carpeta, BasicFileAttributes datos) {
								return carpeta.startsWith("/proc") || carpeta.startsWith("/sys")
										? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
							}

							@Override
							public FileVisitResult visitFile(Path archivo, BasicFileAttributes datos) throws IOException {
								if (datos.isRegularFile() && ((int) Files.getAttribute(archivo, "unix:mode") & 06000) != 0) {
									encontrados.add(archivo);
								}
								return FileVisitResult.CONTINUE;
							}

							@Override
							public FileVisitResult visitFileFailed(Path archivo, IOException e) {
								return FileVisitResult.CONTINUE;
							}
						});
						System.out.println("setuid=" + encontrados);
						return encontrados;
					}
				}
				""", test("@Test void ninguno() throws Exception { assertEquals(java.util.List.of(), Alumno.conSetuid()); }"))
				.passed();
	}

	// ---- Criterio 21

	@Test
	void pasarse_de_memoria_es_memory_limit_y_el_worker_sigue() throws Exception {
		Done heap = grade(limits(60, 384), 30, """
				public class Alumno {
					public static void tragar() {
						var todo = new java.util.ArrayList<long[]>();
						while (true) { todo.add(new long[1_000_000]); }
					}
				}
				""", test("@Test void traga() { Alumno.tragar(); }"));
		// Entre el heap y la memoria directa pasan el tope del contenedor: la mata el kernel y no la JVM.
		Done nativa = grade(limits(60, 384), 30, """
				public class Alumno {
					public static void tragar() throws Exception {
						var todo = new java.util.ArrayList<Object>();
						for (int i = 0; i < 13; i++) { todo.add(new byte[10 << 20]); }
						for (int i = 0; i < 40; i++) { todo.add(java.nio.ByteBuffer.allocateDirect(5 << 20)); }
						Thread.sleep(5000);
					}
				}
				""", test("@Test void traga() throws Exception { Alumno.tragar(); }"));

		for (Done done : List.of(heap, nativa)) {
			System.out.println("Criterio 21: " + done.result().outcome());
			assertThat(done.result().outcome()).as(done.result().stderr()).isEqualTo(Result.Outcome.MEMORY_LIMIT);
			assertThat(done.suite().earned()).isEqualTo(new BigDecimal("0.00"));
		}
		stillGrades();
	}

	// ---- Criterio 22

	private static final String LOOP = "public class Alumno { public static void girar() { while (true) { } } }";
	private static final String LOOP_TEST = "@Test void gira() { Alumno.girar(); }";

	@Test
	void un_bucle_infinito_se_corta_al_tiempo_de_la_suite() throws Exception {
		Done done = grade(limits(60, 512), 5, LOOP, test(LOOP_TEST));

		System.out.println("Criterio 22: TIMEOUT por la suite de 5 s en " + done.elapsed().toMillis() + " ms");
		assertThat(done.result().outcome()).as(done.result().stderr()).isEqualTo(Result.Outcome.TIMEOUT);
		// Salió solo, sin llegar al plazo del contenedor, y cerca del tiempo de la suite: con 30 s en vez de 5 no entra.
		assertThat(done.run().ending()).isEqualTo(ContainerRun.Ending.EXITED);
		assertThat(done.elapsed()).isBetween(Duration.ofSeconds(5), Duration.ofSeconds(25));
	}

	@Test
	void un_bucle_infinito_se_mata_al_plazo_del_trabajo_mas_30_s() throws Exception {
		Done done = grade(limits(5, 512), 60, LOOP, test(LOOP_TEST));

		System.out.println("Criterio 22: TIMEOUT por el plazo de 5 + 30 s en " + done.elapsed().toMillis() + " ms");
		assertThat(done.result().outcome()).as(done.result().stderr()).isEqualTo(Result.Outcome.TIMEOUT);
		assertThat(done.run().ending()).isEqualTo(ContainerRun.Ending.TIMED_OUT);
		assertThat(done.elapsed()).isBetween(Duration.ofSeconds(35), Duration.ofSeconds(45));
	}

	// ---- Criterio 23

	/** 600 procesos que se cortan solos, no una bomba: aun sin tope, la máquina los aguanta. */
	@Test
	void una_bomba_de_procesos_no_pasa_del_tope() throws Exception {
		Done done = grade(new Job.Limits(2, 128, 60, 1024), 30, """
				public class Alumno {
					public static int lanzar() {
						var hijos = new java.util.ArrayList<Process>();
						try {
							for (int i = 0; i < 600; i++) { hijos.add(new ProcessBuilder("sleep", "20").start()); }
						} catch (Throwable e) {
							System.out.println("corte: " + e);
						}
						int lanzados = hijos.size();
						System.out.println("procesos=" + lanzados);
						hijos.forEach(Process::destroyForcibly);
						return lanzados;
					}
				}
				""", test("@Test void seiscientos() { assertTrue(Alumno.lanzar() >= 600); }"));

		done.failedAll(1);
		Matcher started = Pattern.compile("procesos=(\\d+)").matcher(done.result().stderr());
		assertThat(started.find()).as(done.result().stderr()).isTrue();
		System.out.println("Criterio 23: arrancaron " + started.group(1) + " procesos con un tope de 128");
		assertThat(Integer.parseInt(started.group(1))).isLessThan(128);
		stillGrades();
	}
}
