package com.aulaquest.testsupport;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import static org.assertj.core.api.Assertions.assertThat;

/** En los tests las tareas {@code @Scheduled} quedan registradas y no se disparan solas ({@link TareasQuietas}). */
@IntegrationTest
class TareasProgramadasIT {

	private final TaskScheduler scheduler;
	private final ObjectProvider<ScheduledTaskHolder> holders;

	@Autowired
	TareasProgramadasIT(TaskScheduler scheduler, ObjectProvider<ScheduledTaskHolder> holders) {
		this.scheduler = scheduler;
		this.holders = holders;
	}

	@Test
	void una_tarea_registrada_no_se_dispara_sola() throws InterruptedException {
		List<ScheduledTask> tareas = holders.stream().flatMap(holder -> holder.getScheduledTasks().stream()).toList();
		assertThat(tareas).anySatisfy(tarea -> assertThat(tarea.toString()).contains("AttemptExpiryJob"));
		// Con un programador de verdad la próxima vuelta de todas cae dentro del día.
		assertThat(tareas).allSatisfy(tarea -> assertThat(tarea.nextExecution()).as(tarea.toString())
				.isAfter(Instant.now().plus(Duration.ofDays(1))));

		CountDownLatch corrio = new CountDownLatch(1);
		var pendiente = scheduler.schedule(corrio::countDown, Instant.now());
		try {
			assertThat(corrio.await(200, TimeUnit.MILLISECONDS)).isFalse();
		} finally {
			pendiente.cancel(true);
		}
	}
}
