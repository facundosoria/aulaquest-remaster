package com.aulaquest.grader.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Lo que el hilo del barrido hace con una falla que no esperaba. */
@Timeout(30)
class BarridoInesperadoTest {

	@TempDir
	Path dir;

	private World world;

	@BeforeEach
	void open() {
		world = new World(dir);
	}

	@AfterEach
	void close() throws Exception {
		world.folders.close();
	}

	private Worker worker(Runnable sweep) {
		return new Worker(world, new Worker.Machine() {
			@Override
			public void check() {
			}

			@Override
			public void sweep() {
				sweep.run();
			}
		}, world.cycle(), new Worker.Timing(Duration.ofMillis(5), Duration.ofMillis(5), Duration.ofMillis(100),
				Duration.ofSeconds(2), Duration.ofSeconds(2)), System::nanoTime, world.log);
	}

	@Test
	void un_error_en_el_hilo_del_barrido_apaga_el_worker() throws Exception {
		Worker worker = worker(() -> {
			throw new AssertionError("sin memoria, por ejemplo");
		});
		FutureTask<Boolean> run = new FutureTask<>(worker::run);
		Thread.ofPlatform().daemon().start(run);

		try {
			assertThat(run.get(10, TimeUnit.SECONDS)).isFalse();
		} finally {
			worker.stop();
		}
	}

	@Test
	void una_falla_inesperada_al_barrer_se_avisa_y_se_sigue_barriendo() throws Exception {
		CountDownLatch sweeps = new CountDownLatch(3);
		Worker worker = worker(() -> {
			sweeps.countDown();
			throw new IllegalStateException("lo que sea");
		});
		FutureTask<Boolean> run = new FutureTask<>(worker::run);
		Thread.ofPlatform().daemon().start(run);

		assertThat(sweeps.await(10, TimeUnit.SECONDS)).isTrue();
		worker.stop();

		assertThat(run.get(10, TimeUnit.SECONDS)).isTrue();
		assertThat(world.log()).contains("falla inesperada al barrer");
	}
}
