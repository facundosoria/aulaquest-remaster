package com.aulaquest.grader.worker;

import static com.aulaquest.grader.worker.World.completed;
import static com.aulaquest.grader.worker.World.corridor;
import static com.aulaquest.grader.worker.World.exited;
import static com.aulaquest.grader.worker.World.job;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.aulaquest.grader.client.Monolith;
import com.aulaquest.grader.client.MonolithClient.FileKind;
import com.aulaquest.grader.client.MonolithClient.Receipt;
import com.aulaquest.grader.client.MonolithException;
import com.aulaquest.grader.client.MonolithException.Kind;
import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Las esperas largas no se hacen: se anotan. Los plazos de los tests solo evitan que un fallo cuelgue la corrida. */
@Timeout(30)
class WorkerTest {

	private static final Duration NEVER = Duration.ofHours(1);

	@TempDir
	Path dir;

	private World world;
	private final List<Duration> waits = new ArrayList<>();
	private final AtomicInteger sweeps = new AtomicInteger();
	private volatile boolean dockerDown;

	private final Worker.Machine machine = new Worker.Machine() {
		@Override
		public void check() throws ContainerException {
			if (dockerDown) {
				throw new ContainerException("Docker no contestó a tiempo: info.");
			}
		}

		@Override
		public void sweep() {
			sweeps.incrementAndGet();
		}
	};

	@BeforeEach
	void open() {
		world = new World(dir);
	}

	@AfterEach
	void close() throws Exception {
		world.folders.close();
	}

	private Worker worker(JobCycle cycle, Worker.Timing timing) {
		return new Worker(world, machine, cycle, timing, System::nanoTime, world.log);
	}

	private Worker worker(JobCycle cycle) {
		return worker(cycle, new Worker.Timing(Duration.ofMillis(5), NEVER, NEVER));
	}

	private void turn(Worker worker, Backoff backoff) {
		worker.turn(backoff, time -> {
			waits.add(time);
			return true;
		});
	}

	@Test
	void sin_docker_no_pide_trabajo_y_espera_cada_vez_mas_con_un_tope() {
		dockerDown = true;
		Worker worker = worker(world.cycle());
		Backoff backoff = new Backoff();

		for (int i = 0; i < 9; i++) {
			turn(worker, backoff);
		}

		assertThat(world.claimed).isZero();
		assertThat(waits).extracting(Duration::toSeconds)
				.containsExactly(1L, 2L, 4L, 8L, 16L, 32L, 60L, 60L, 60L);
	}

	@Test
	void con_el_monolito_caido_o_la_credencial_mala_espera_cada_vez_mas_y_al_andar_vuelve_a_empezar() {
		world.claims.addAll(List.of(Kind.UNAVAILABLE, Kind.UNAUTHORIZED, Kind.PROTOCOL));
		Worker worker = worker(world.cycle());
		Backoff backoff = new Backoff();

		for (int i = 0; i < 4; i++) {
			turn(worker, backoff);
		}
		world.claims.add(Kind.UNAVAILABLE);
		turn(worker, backoff);

		assertThat(waits).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4),
				Duration.ofMillis(5), Duration.ofSeconds(1));
	}

	@Test
	void una_falla_de_la_maquina_con_un_trabajo_tambien_espera() {
		world.claims.addAll(List.of(job(), job()));
		Worker worker = worker(world.cycle(spec -> {
			throw new ContainerException("Falló el pedido a Docker: start.");
		}, corridor(completed(""))));
		Backoff backoff = new Backoff();

		turn(worker, backoff);
		turn(worker, backoff);

		assertThat(waits).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
	}

	@Test
	void despues_de_un_trabajo_que_salio_pide_el_siguiente_sin_esperar() {
		world.claims.add(job());

		turn(worker(world.cycle()), new Backoff());

		assertThat(world.submitted).hasSize(1);
		assertThat(waits).isEmpty();
	}

	@Test
	void corre_dos_trabajos_a_la_vez_y_apagar_espera_a_que_terminen() throws Exception {
		world.claims.addAll(List.of(job(), job(), job()));
		CountDownLatch both = new CountDownLatch(2);
		CountDownLatch finish = new CountDownLatch(1);
		Worker worker = worker(world.cycle(spec -> {
			both.countDown();
			await(finish);
			return exited();
		}, corridor(completed("bien"))));
		Thread main = Thread.ofPlatform().start(worker::run);

		assertThat(both.await(10, TimeUnit.SECONDS)).as("dos a la vez").isTrue();
		assertThat(world.claimed).as("no hay un tercer lugar").isEqualTo(2);
		Thread stop = Thread.ofPlatform().start(worker::stop);
		while (!world.log().contains("apagando")) {
			Thread.onSpinWait();
		}
		assertThat(stop.join(Duration.ofMillis(100))).as("espera a los trabajos").isFalse();
		finish.countDown();
		stop.join();
		main.join();

		assertThat(world.submitted).hasSize(2);
		assertThat(world.claimed).as("apagándose no pide más").isEqualTo(2);
		assertThat(sweeps).hasPositiveValue();
		assertThat(world.folders()).isZero();
	}

	@Test
	void pasada_la_gracia_corta_el_trabajo_no_manda_nada_y_lo_dice() throws Exception {
		world.claims.add(job());
		CountDownLatch running = new CountDownLatch(1);
		Worker worker = worker(world.cycle(spec -> {
			running.countDown();
			try {
				Thread.sleep(NEVER);
			} catch (InterruptedException e) {
				throw new ContainerException("Se interrumpió la espera del contenedor.");
			}
			return exited();
		}, corridor(completed(""))), new Worker.Timing(Duration.ofMillis(5), NEVER, Duration.ofMillis(50)));
		AtomicBoolean clean = new AtomicBoolean();
		Thread main = Thread.ofPlatform().start(() -> clean.set(worker.run()));
		running.await();

		worker.stop();
		main.join();

		assertThat(clean).isTrue();
		assertThat(world.submitted).isEmpty();
		assertThat(world.log()).contains("se corta el trabajo", "sin resultado", "interrumpió");
		assertThat(world.folders()).isZero();
	}

	@Test
	void un_trabajo_que_rompe_algo_no_tumba_al_worker_ni_al_otro_lugar() throws Exception {
		world.claims.addAll(List.of(job(), job(), job()));
		AtomicInteger runs = new AtomicInteger();
		CountDownLatch done = new CountDownLatch(2);
		Worker worker = worker(world.cycle(spec -> {
			if (runs.incrementAndGet() == 1) {
				throw new IllegalStateException();
			}
			done.countDown();
			return exited();
		}, corridor(completed(""))));
		Thread main = Thread.ofPlatform().start(worker::run);

		assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
		worker.stop();
		main.join();

		assertThat(world.submitted).hasSize(2);
	}

	@Test
	void si_un_lugar_se_muere_el_worker_termina_para_que_lo_reinicien() {
		world.claims.add(job());
		Worker worker = worker(world.cycle(spec -> {
			throw new OutOfMemoryError("de prueba");
		}, corridor(completed(""))));

		assertThat(worker.run()).isFalse();
	}

	@Test
	void barre_cada_tanto_aunque_un_barrido_falle() throws Exception {
		CountDownLatch swept = new CountDownLatch(3);
		Worker worker = new Worker(world, new Worker.Machine() {
			@Override
			public void check() {
			}

			@Override
			public void sweep() throws ContainerException {
				swept.countDown();
				throw new ContainerException("Docker no contestó a tiempo: list.");
			}
		}, world.cycle(), new Worker.Timing(Duration.ofMillis(5), Duration.ofMillis(5), NEVER), System::nanoTime,
				world.log);
		Thread main = Thread.ofPlatform().start(worker::run);

		assertThat(swept.await(10, TimeUnit.SECONDS)).isTrue();
		worker.stop();
		main.join();

		assertThat(world.log()).contains("no se pudo barrer");
	}

	@Test
	void si_empieza_a_apagarse_mientras_comprueba_no_toma_otro_trabajo() throws Exception {
		world.claims.addAll(List.of(job(), job()));
		CountDownLatch checking = new CountDownLatch(2);
		CountDownLatch checked = new CountDownLatch(1);
		Worker worker = new Worker(world, new Worker.Machine() {
			@Override
			public void check() {
				checking.countDown();
				await(checked);
			}

			@Override
			public void sweep() {
			}
		}, world.cycle(), new Worker.Timing(Duration.ofMillis(5), NEVER, NEVER), System::nanoTime, world.log);
		Thread main = Thread.ofPlatform().start(worker::run);
		assertThat(checking.await(10, TimeUnit.SECONDS)).isTrue();

		Thread stop = Thread.ofPlatform().start(worker::stop);
		while (!world.log().contains("apagando")) {
			Thread.onSpinWait();
		}
		checked.countDown();
		stop.join();
		main.join();

		assertThat(world.claimed).isZero();
	}

	@Test
	void un_trabajo_que_ya_no_es_suyo_tambien_espera_y_cada_vez_mas() {
		world.claims.addAll(List.of(job(), job(), job()));
		world.submissions.addAll(List.of(Kind.NOT_FOUND, Kind.CLOSED));
		Worker worker = worker(world.cycle());
		Backoff backoff = new Backoff();

		turn(worker, backoff);
		turn(worker, backoff);
		turn(worker, backoff);

		assertThat(waits).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
	}

	/** La respuesta de un pedido puede tardar: el lease ya corre mientras tanto. */
	@Test
	void el_lease_se_cuenta_desde_que_se_pide_el_trabajo() {
		world.claims.add(job());
		world.submissions.add(Kind.UNAVAILABLE);
		Monolith slow = new Monolith() {
			@Override
			public Optional<Job> claim() throws MonolithException {
				Optional<Job> claimed = world.claim();
				// El tiempo del trabajo (60 s) y el margen (150 s).
				world.nanos += Duration.ofSeconds(210).toNanos();
				return claimed;
			}

			@Override
			public void download(Job job, FileKind kind, Path target) throws MonolithException {
				world.download(job, kind, target);
			}

			@Override
			public Receipt submit(Job job, Result result) throws MonolithException {
				return world.submit(job, result);
			}
		};
		JobCycle cycle = new JobCycle(world.config, slow, spec -> exited(), corridor(completed("")), world.folders,
				() -> world.nanos, world.log);

		turn(new Worker(slow, machine, cycle, new Worker.Timing(NEVER, NEVER, NEVER), () -> world.nanos, world.log),
				new Backoff());

		assertThat(world.submitted).as("con el lease vencido no insiste").hasSize(1);
	}

	/** Los tiempos de las decisiones 363 y 364, y el apagado entero bajo el TimeoutStopSec=150 del servicio. */
	@Test
	void los_tiempos_de_siempre_entran_en_el_plazo_del_servicio() {
		Worker.Timing timing = Worker.Timing.DEFAULT;

		assertThat(timing).isEqualTo(new Worker.Timing(Duration.ofSeconds(2), Duration.ofSeconds(60),
				Duration.ofSeconds(60), Duration.ofSeconds(65), Duration.ofSeconds(15)));
		assertThat(timing.grace().plus(timing.cut()).plus(timing.lastSweep()))
				.isLessThanOrEqualTo(Duration.ofSeconds(140));
	}

	@Test
	void con_docker_colgado_el_apagado_no_se_estira() throws Exception {
		world.claims.addAll(List.of(job(), job()));
		CountDownLatch running = new CountDownLatch(2);
		CountDownLatch sweeping = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		// Como un pedido a Docker: no atiende la interrupción.
		JobCycle cycle = world.cycle(spec -> {
			running.countDown();
			hang(release);
			return exited();
		}, corridor(completed("")));
		Worker worker = new Worker(world, new Worker.Machine() {
			@Override
			public void check() {
			}

			@Override
			public void sweep() {
				sweeping.countDown();
				hang(release);
			}
		}, cycle, new Worker.Timing(Duration.ofMillis(5), Duration.ofMillis(5), Duration.ofMillis(100),
				Duration.ofSeconds(2), Duration.ofMillis(500)), System::nanoTime, world.log);
		Thread main = Thread.ofPlatform().start(worker::run);
		try {
			assertThat(running.await(10, TimeUnit.SECONDS)).isTrue();
			assertThat(sweeping.await(10, TimeUnit.SECONDS)).isTrue();

			Thread stop = Thread.ofPlatform().daemon().start(worker::stop);

			// Gracia, un solo plazo de corte para los dos lugares y el último barrido: 2,6 s. Uno por lugar serían 4,6.
			assertThat(stop.join(Duration.ofMillis(3800))).isTrue();
			assertThat(world.log()).contains("lugar-1 no terminó", "lugar-2 no terminó", "el barrido no terminó");
		} finally {
			release.countDown();
			main.join();
			while (world.folders() > 0) {
				Thread.sleep(10);
			}
		}
	}

	private static void hang(CountDownLatch release) {
		boolean interrupted = false;
		while (true) {
			try {
				release.await();
				break;
			} catch (InterruptedException e) {
				interrupted = true;
			}
		}
		if (interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await();
		} catch (InterruptedException e) {
			throw new AssertionError(e);
		}
	}
}
