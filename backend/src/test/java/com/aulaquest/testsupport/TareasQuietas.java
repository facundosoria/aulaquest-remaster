package com.aulaquest.testsupport;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Delayed;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;

/**
 * El programador de tareas de los tests: acepta las {@code @Scheduled}, que quedan registradas con su cron en
 * {@code ScheduledTaskHolder}, y no corre ninguna. Una tarea disparada por el reloj en medio de un test le cambia los
 * datos; el test que la necesita la corre él.
 */
class TareasQuietas implements TaskScheduler {

	@Override
	public ScheduledFuture<?> schedule(Runnable task, Trigger trigger) {
		return nunca(task);
	}

	@Override
	public ScheduledFuture<?> schedule(Runnable task, Instant startTime) {
		return nunca(task);
	}

	@Override
	public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Instant startTime, Duration period) {
		return nunca(task);
	}

	@Override
	public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Duration period) {
		return nunca(task);
	}

	@Override
	public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Instant startTime, Duration delay) {
		return nunca(task);
	}

	@Override
	public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Duration delay) {
		return nunca(task);
	}

	private static ScheduledFuture<?> nunca(Runnable task) {
		return new Pendiente(task);
	}

	/** Una ejecución que queda pendiente para siempre, y que se puede cancelar al cerrar el contexto. */
	private static final class Pendiente extends FutureTask<Void> implements ScheduledFuture<Void> {

		Pendiente(Runnable task) {
			super(task, null);
		}

		@Override
		public long getDelay(TimeUnit unit) {
			return unit.convert(Duration.ofDays(36_500));
		}

		@Override
		public int compareTo(Delayed other) {
			return Long.compare(getDelay(TimeUnit.NANOSECONDS), other.getDelay(TimeUnit.NANOSECONDS));
		}
	}
}
