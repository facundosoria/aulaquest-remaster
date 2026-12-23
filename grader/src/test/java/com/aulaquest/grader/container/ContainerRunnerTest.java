package com.aulaquest.grader.container;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.aulaquest.grader.container.ContainerRun.Ending;
import com.aulaquest.grader.job.Job;

/** El ciclo del contenedor contra un demonio de mentira; contra Docker de verdad, {@code TrabajosHostilesIT}. */
@Timeout(20)
class ContainerRunnerTest {

	private final FakeDocker docker = new FakeDocker();
	private final ByteArrayOutputStream warnings = new ByteArrayOutputStream();

	private ContainerRunner runner(Duration allowance) {
		return new ContainerRunner(new DockerApi(() -> docker), allowance, new PrintStream(warnings, true));
	}

	private static ContainerSpec spec() {
		return new ContainerSpec(UUID.randomUUID(), "registry.example/sonda@sha256:" + "a".repeat(64),
				new Job.Limits(1, 32, 1, 256), List.of(), null);
	}

	private static FakeDocker.Answer answer(String body) {
		return new FakeDocker.Answer(200, body.getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void crea_arranca_espera_lee_la_salida_y_borra() throws Exception {
		docker.on("inspect", answer(FakeDocker.state(true, 0, false)), answer(FakeDocker.state(false, 3, false)));
		byte[] out = FakeDocker.frame(1, "hola");
		byte[] err = FakeDocker.frame(2, "chau");
		byte[] both = java.util.Arrays.copyOf(out, out.length + err.length);
		System.arraycopy(err, 0, both, out.length, err.length);
		docker.on("logs", new FakeDocker.Answer(200, both));

		ContainerRun run = runner(Duration.ofSeconds(30)).run(spec());

		assertThat(run).isEqualTo(new ContainerRun(Ending.EXITED, 3, "hola", "chau", false, 8));
		assertThat(docker.steps()).containsExactly("create", "start", "inspect", "inspect", "logs", "remove");
		assertThat(docker.requests.get(0)).startsWith("POST /v1.44/containers/create?name=grader-");
		assertThat(docker.requests.getLast()).startsWith("DELETE /v1.44/containers/grader-").endsWith("?force=1&v=1");
		assertThat(docker.created).doesNotContain("Cmd");
	}

	@Test
	void el_margen_es_de_30_s_y_el_plazo_de_cada_pedido_tambien() {
		ContainerRunner runner = new ContainerRunner(new DockerApi(() -> docker), new PrintStream(warnings, true));

		assertThat(runner.allowance).isEqualTo(Duration.ofSeconds(30));
		assertThat(new DockerApi(() -> docker).callTimeout).isEqualTo(Duration.ofSeconds(30));
	}

	@Test
	void de_cada_salida_quedan_64_kib() throws Exception {
		docker.on("logs", new FakeDocker.Answer(200, FakeDocker.frame(1, "a".repeat(70_000))));

		ContainerRun run = runner(Duration.ZERO).run(spec());

		assertThat(run.stdout()).hasSize(65_536);
		assertThat(run.truncated()).isTrue();
	}

	@Test
	void pasado_el_plazo_lo_mata_lee_lo_que_hay_y_lo_borra() throws Exception {
		docker.on("inspect", 200, FakeDocker.state(true, 0, false));
		long start = System.nanoTime();

		ContainerRun run = runner(Duration.ofMillis(-800)).run(spec());

		assertThat(run.ending()).isEqualTo(Ending.TIMED_OUT);
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(200));
		assertThat(docker.steps()).endsWith("inspect", "kill", "logs", "remove");
	}

	/** Si terminó justo antes de matarlo, Docker contesta 409: sigue siendo un {@code TIMEOUT}. */
	@Test
	void matar_uno_que_ya_termino_no_es_una_falla() throws Exception {
		docker.on("inspect", 200, FakeDocker.state(true, 0, false));
		docker.on("kill", 409, "");

		assertThat(runner(Duration.ofSeconds(-1)).run(spec()).ending()).isEqualTo(Ending.TIMED_OUT);
	}

	@Test
	void sin_memoria_solo_si_ademas_salio_mal() throws Exception {
		docker.on("inspect", 200, FakeDocker.state(false, 137, true));
		assertThat(runner(Duration.ZERO).run(spec()).ending()).isEqualTo(Ending.OOM_KILLED);

		docker.on("inspect", 200, FakeDocker.state(false, 0, true));
		assertThat(runner(Duration.ZERO).run(spec()).ending()).isEqualTo(Ending.EXITED);

		docker.on("inspect", 200, FakeDocker.state(false, 137, false));
		assertThat(runner(Duration.ZERO).run(spec()).ending()).isEqualTo(Ending.EXITED);
	}

	/** Docker recibe la falta de memoria aparte del final: puede decir que terminó y recién después por qué. */
	@Test
	void sin_memoria_tambien_si_docker_lo_avisa_despues_de_que_termino() throws Exception {
		FakeDocker.Answer ended = new FakeDocker.Answer(200, FakeDocker.state(false, 137, false).getBytes(UTF_8));
		FakeDocker.Answer late = new FakeDocker.Answer(200, FakeDocker.state(false, 137, true).getBytes(UTF_8));
		docker.on("inspect", ended, ended, late);

		assertThat(runner(Duration.ofSeconds(30)).run(spec()).ending()).isEqualTo(Ending.OOM_KILLED);
	}

	/** El aviso tarde se espera solo si lo mataron: una falla común no demora. */
	@Test
	void una_salida_con_error_que_no_es_137_no_espera_nada() throws Exception {
		docker.on("inspect", 200, FakeDocker.state(false, 1, false));

		assertThat(runner(Duration.ofSeconds(30)).run(spec()).ending()).isEqualTo(Ending.EXITED);
		assertThat(docker.steps()).filteredOn("inspect"::equals).hasSize(1);
	}

	@Test
	void si_algo_falla_a_mitad_de_camino_igual_lo_borra() {
		for (String step : List.of("create", "start", "inspect", "logs", "kill")) {
			FakeDocker broken = new FakeDocker();
			if (step.equals("kill")) {
				broken.on("inspect", 200, FakeDocker.state(true, 0, false));
			}
			broken.on(step, 500, "{\"message\":\"algo interno del demonio\"}");
			ContainerRunner runner = new ContainerRunner(new DockerApi(() -> broken), Duration.ofSeconds(-1),
					new PrintStream(warnings, true));

			assertThatExceptionOfType(ContainerException.class).as(step).isThrownBy(() -> runner.run(spec()))
					.withMessageContaining(step).withMessageNotContaining("interno");
			assertThat(broken.steps()).as(step).endsWith("remove");
		}
	}

	@Test
	void una_respuesta_que_no_se_entiende_no_es_un_resultado() {
		for (String body : List.of("{}", "no es json", "{\"State\":{\"Running\":false}}")) {
			docker.on("inspect", 200, body);
			assertThatExceptionOfType(ContainerException.class).as(body)
					.isThrownBy(() -> runner(Duration.ZERO).run(spec()));
		}
		byte[] cut = java.util.Arrays.copyOf(FakeDocker.frame(1, "hola"), 10);
		docker.on("inspect", 200, FakeDocker.state(false, 0, false));
		docker.on("logs", new FakeDocker.Answer(200, cut));
		assertThatExceptionOfType(ContainerException.class).isThrownBy(() -> runner(Duration.ZERO).run(spec()));
	}

	@Test
	void si_no_se_puede_borrar_lo_avisa_y_no_pierde_el_resultado() throws Exception {
		docker.on("remove", 500, "");

		assertThat(runner(Duration.ZERO).run(spec()).ending()).isEqualTo(Ending.EXITED);
		assertThat(warnings.toString()).contains("no se pudo borrar el contenedor grader-");
	}

	@Test
	void interrumpido_borra_el_contenedor_y_deja_la_marca_puesta() {
		docker.on("inspect", 200, FakeDocker.state(true, 0, false));
		Thread.currentThread().interrupt();
		try {
			assertThatExceptionOfType(ContainerException.class)
					.isThrownBy(() -> runner(Duration.ofSeconds(30)).run(spec()));
			assertThat(docker.steps()).endsWith("remove");
			assertThat(Thread.currentThread().isInterrupted()).isTrue();
		} finally {
			Thread.interrupted();
		}
	}

	/** Sobre una tubería de Windows, interrumpir al hilo que pide lo dejaba esperando para siempre. */
	@Test
	void el_pedido_a_docker_no_corre_en_el_hilo_que_se_interrumpe() throws Exception {
		CountDownLatch asked = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		AtomicReference<Boolean> transportInterrupted = new AtomicReference<>();
		docker.before("start", () -> {
			asked.countDown();
			try {
				answer.await();
				transportInterrupted.set(false);
			} catch (InterruptedException e) {
				transportInterrupted.set(true);
			}
		});
		docker.on("inspect", 200, FakeDocker.state(true, 0, false));
		AtomicReference<Exception> thrown = new AtomicReference<>();
		Thread worker = new Thread(() -> {
			try {
				runner(Duration.ofSeconds(30)).run(spec());
			} catch (ContainerException e) {
				thrown.set(e);
			}
		});
		worker.start();
		asked.await();

		worker.interrupt();
		answer.countDown();
		worker.join();

		assertThat(transportInterrupted).hasValue(false);
		assertThat(thrown.get()).hasMessageContaining("interrumpió la espera");
		assertThat(docker.steps()).endsWith("remove");
	}

	/** La corrida va en otro hilo: sin plazo, el pedido no vuelve ni con interrupciones y el test tiene que fallar. */
	@Test
	void un_pedido_que_docker_no_contesta_vence_y_borra() throws Exception {
		CountDownLatch never = new CountDownLatch(1);
		docker.before("start", () -> {
			try {
				never.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		ContainerRunner runner = new ContainerRunner(new DockerApi(() -> docker, Duration.ofMillis(200)),
				Duration.ZERO, new PrintStream(warnings, true));
		AtomicReference<Exception> thrown = new AtomicReference<>();
		Thread worker = new Thread(() -> {
			try {
				runner.run(spec());
			} catch (ContainerException e) {
				thrown.set(e);
			}
		});
		worker.setDaemon(true);
		worker.start();
		try {
			assertThat(worker.join(Duration.ofSeconds(5))).as("el pedido venció").isTrue();
			assertThat(thrown.get()).hasMessageContaining("no contestó a tiempo: start");
			assertThat(docker.steps()).endsWith("remove");
		} finally {
			never.countDown();
		}
	}
}
