package com.aulaquest.grader;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.worker.Unwritable;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * Lo que {@code GraderMain.serve} arma: cada pieza tiene sus tests, y esto prueba que estén conectadas. Corre en un
 * proceso aparte ({@code ArmadoMain}) para que el apagado sea el de verdad.
 */
@Timeout(120)
class ArmadoTest {

	private static final long NEVER = Duration.ofHours(1).toMillis();

	@TempDir
	Path dir;

	private final AtomicInteger claims = new AtomicInteger();
	private final List<String> output = new CopyOnWriteArrayList<>();
	private HttpServer monolith;
	private Process worker;
	private Thread reader;

	@BeforeEach
	void listen() throws IOException {
		monolith = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		monolith.createContext("/", exchange -> {
			claims.incrementAndGet();
			exchange.sendResponseHeaders(204, -1);
			exchange.close();
		});
		monolith.start();
	}

	@AfterEach
	void stop() throws InterruptedException {
		if (worker != null) {
			worker.destroyForcibly().waitFor();
			reader.join();
		}
		monolith.stop(0);
	}

	private void start(String first, String later, int cpus, long sweepMillis) throws IOException {
		Map<String, String> values = Configs.valid();
		values.put("monolith.url", "http://localhost:" + monolith.getAddress().getPort());
		values.put("worker.id", "armado");
		Path temporary = Files.createDirectory(dir.resolve("tmp"));
		worker = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
				"-Djava.io.tmpdir=" + temporary, "-Dstdout.encoding=UTF-8", "-cp",
				System.getProperty("java.class.path"), ArmadoMain.class.getName(),
				Configs.write(dir, values).toString(), first, later, Integer.toString(cpus), Long.toString(sweepMillis))
				.redirectErrorStream(true).start();
		reader = Thread.ofPlatform().start(() -> {
			try (BufferedReader lines = new BufferedReader(
					new InputStreamReader(worker.getInputStream(), StandardCharsets.UTF_8))) {
				lines.lines().forEach(output::add);
			} catch (IOException | java.io.UncheckedIOException e) {
				output.add(e.toString());
			}
		});
	}

	private void await(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
		while (!condition.getAsBoolean()) {
			assertThat(System.nanoTime()).as("no pasó; salida: %s", output).isLessThan(deadline);
			Thread.sleep(20);
		}
	}

	private int exit() throws InterruptedException {
		assertThat(worker.waitFor(20, TimeUnit.SECONDS)).as("terminó; salida: %s", output).isTrue();
		reader.join();
		return worker.exitValue();
	}

	private long sweeps() {
		return output.stream().filter(line -> line.contains("/containers/json")).count();
	}

	private boolean said(String text) {
		return output.stream().anyMatch(line -> line.contains(text));
	}

	@Test
	void sin_cgroup_v2_no_arranca_ni_barre_ni_pide() throws Exception {
		start("1", "1", 8, NEVER);

		assertThat(exit()).isEqualTo(1);
		assertThat(said("El worker no arranca")).isTrue();
		assertThat(sweeps()).isZero();
		assertThat(claims).hasValue(0);
	}

	@Test
	void con_menos_cpu_que_max_cpus_no_arranca() throws Exception {
		start("2", "2", 1, NEVER);

		assertThat(exit()).isEqualTo(1);
		assertThat(said("menos CPU")).isTrue();
		assertThat(claims).hasValue(0);
	}

	@Test
	void vuelve_a_comprobar_docker_antes_de_pedir() throws Exception {
		start("2", "1", 8, NEVER);

		await(() -> said("no se pide trabajo") || claims.get() > 0);

		assertThat(claims).hasValue(0);
	}

	@Test
	void comprueba_la_carpeta_de_trabajo_antes_de_pedir() throws Exception {
		start("2", "2", 8, NEVER);
		await(() -> claims.get() > 0);

		Unwritable closed = new Unwritable(dir.resolve("tmp/aulaquest-grader-armado-jobs"));
		try {
			await(() -> said("No se puede escribir en la carpeta de trabajo"));
		} finally {
			closed.restore();
		}
	}

	@Test
	void barre_cada_tanto() throws Exception {
		start("2", "2", 8, 100);

		await(() -> sweeps() >= 3);
	}

	@Test
	void al_apagarse_deja_de_pedir_y_barre() throws Exception {
		start("2", "2", 8, NEVER);
		await(() -> claims.get() > 0);
		assertThat(sweeps()).as("el del arranque").isEqualTo(1);

		worker.getOutputStream().close();

		assertThat(exit()).isZero();
		assertThat(said("apagando")).isTrue();
		assertThat(sweeps()).as("el del arranque y el del apagado").isEqualTo(2);
	}
}
