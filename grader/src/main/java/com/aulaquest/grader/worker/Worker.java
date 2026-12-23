package com.aulaquest.grader.worker;

import java.io.IOException;
import java.io.PrintStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import com.aulaquest.grader.client.Monolith;
import com.aulaquest.grader.client.MonolithException;
import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.job.Job;

/**
 * Los lugares del worker: cada uno, en su hilo, pide un trabajo, lo corre entero y vuelve a pedir. Antes de pedir
 * mira que la máquina pueda correr; tomar un trabajo para no correrlo le gasta uno de sus dos intentos.
 */
public final class Worker {

	public static final int SLOTS = 2;

	/** Lo que tiene que andar antes de pedir un trabajo, y el barrido de lo que quedó. */
	public interface Machine {

		void check() throws ContainerException, IOException;

		void sweep() throws ContainerException;
	}

	/**
	 * El apagado dura a lo sumo {@code grace}, {@code cut} y {@code lastSweep} seguidos, responda o no Docker: tienen
	 * que entrar en el {@code TimeoutStopSec} del servicio (150 s).
	 *
	 * @param idle      entre dos pedidos cuando no hay trabajo
	 * @param sweep     cada cuánto se barre
	 * @param grace     cuánto se espera al apagar antes de cortar los trabajos en curso
	 * @param cut       cuánto se espera a que terminen los cortados, todos a la vez
	 * @param lastSweep cuánto se espera el barrido del final
	 */
	public record Timing(Duration idle, Duration sweep, Duration grace, Duration cut, Duration lastSweep) {

		public static final Timing DEFAULT =
				new Timing(Duration.ofSeconds(2), Duration.ofSeconds(60), Duration.ofSeconds(60));

		/** Con el corte y el último barrido de siempre: borrar un contenedor son dos pedidos a Docker de hasta 30 s. */
		public Timing(Duration idle, Duration sweep, Duration grace) {
			this(idle, sweep, grace, Duration.ofSeconds(65), Duration.ofSeconds(15));
		}
	}

	private final Monolith monolith;
	private final Machine machine;
	private final JobCycle cycle;
	private final Timing timing;
	private final LongSupplier nanos;
	private final PrintStream log;
	private final CountDownLatch stopping = new CountDownLatch(1);
	private final CountDownLatch stopped = new CountDownLatch(1);
	private volatile boolean crashed;

	public Worker(Monolith monolith, Machine machine, JobCycle cycle, Timing timing, LongSupplier nanos,
			PrintStream log) {
		this.monolith = monolith;
		this.machine = machine;
		this.cycle = cycle;
		this.timing = timing;
		this.nanos = nanos;
		this.log = log;
	}

	/**
	 * Trabaja hasta {@link #stop()}.
	 *
	 * @return {@code false} si paró porque se murió un lugar: el proceso tiene que salir y reiniciarse
	 */
	public boolean run() {
		List<Thread> slots = new ArrayList<>();
		for (int slot = 1; slot <= SLOTS; slot++) {
			slots.add(Thread.ofPlatform().name("lugar-" + slot).start(() -> guarded(this::slot)));
		}
		// En su hilo: un barrido que Docker no contesta no puede demorar el apagado.
		Thread.ofPlatform().daemon().name("barrido").start(() -> guarded(this::sweeps));
		try {
			stopping.await();
			drain(slots);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} finally {
			stopping.countDown();
			stopped.countDown();
		}
		return !crashed;
	}

	/** Deja de pedir y vuelve cuando {@link #run()} terminó. */
	public void stop() {
		stopping.countDown();
		try {
			stopped.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private void drain(List<Thread> slots) throws InterruptedException {
		log.println("grader: apagando; no se piden más trabajos.");
		long deadline = nanos.getAsLong() + timing.grace().toNanos();
		for (Thread slot : slots) {
			slot.join(Duration.ofNanos(Math.max(1, deadline - nanos.getAsLong())));
		}
		slots.stream().filter(Thread::isAlive).forEach(slot -> {
			log.println("grader: se corta el trabajo de " + slot.getName() + ".");
			slot.interrupt();
		});
		long cut = nanos.getAsLong() + timing.cut().toNanos();
		for (Thread slot : slots) {
			if (!slot.join(Duration.ofNanos(Math.max(1, cut - nanos.getAsLong())))) {
				log.println("grader: " + slot.getName() + " no terminó; el barrido del próximo arranque limpia.");
			}
		}
		Thread last = Thread.ofPlatform().daemon().name("barrido-final").start(this::sweep);
		if (!last.join(timing.lastSweep())) {
			log.println("grader: el barrido no terminó; el del próximo arranque limpia.");
		}
	}

	private void sweeps() {
		try {
			while (!stopping.await(timing.sweep().toNanos(), TimeUnit.NANOSECONDS)) {
				sweep();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private void sweep() {
		try {
			machine.sweep();
		} catch (ContainerException e) {
			log.println("grader: no se pudo barrer: " + e.getMessage());
		} catch (RuntimeException e) {
			log.println("grader: falla inesperada al barrer (" + e.getClass().getName() + JobCycle.where(e) + ").");
		}
	}

	private void slot() {
		Backoff backoff = new Backoff();
		while (stopping.getCount() > 0) {
			turn(backoff, this::pause);
		}
	}

	/** Un Error (sin memoria, por ejemplo) mata el hilo: se apaga todo antes que seguir con un lugar menos. */
	private void guarded(Runnable work) {
		boolean clean = false;
		try {
			work.run();
			clean = true;
		} finally {
			if (!clean) {
				crashed = true;
				stopping.countDown();
			}
		}
	}

	/** Una vuelta de un lugar: a lo sumo un trabajo y una espera. */
	void turn(Backoff backoff, Pause pause) {
		try {
			machine.check();
			// Comprobar puede tardar: si mientras tanto empezó el apagado, ya no se pide.
			if (stopping.getCount() == 0) {
				return;
			}
			long claimed = nanos.getAsLong();
			Optional<Job> job = monolith.claim();
			if (job.isEmpty()) {
				backoff.reset();
				pause.await(timing.idle());
			} else if (cycle.run(job.get(), claimed, pause) == JobCycle.End.DONE) {
				backoff.reset();
			} else {
				pause.await(backoff.next());
			}
		} catch (ContainerException | IOException | MonolithException e) {
			log.println("grader: no se pide trabajo: " + e.getMessage());
			pause.await(backoff.next());
		} catch (RuntimeException e) {
			log.println("grader: falla inesperada (" + e.getClass().getName() + JobCycle.where(e) + ").");
			pause.await(backoff.next());
		}
	}

	private boolean pause(Duration time) {
		try {
			return !stopping.await(time.toNanos(), TimeUnit.NANOSECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
	}
}
