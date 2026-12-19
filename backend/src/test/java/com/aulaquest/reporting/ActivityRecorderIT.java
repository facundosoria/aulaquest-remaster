package com.aulaquest.reporting;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.application.ActivityRecorder;
import com.aulaquest.reporting.domain.StudentActivity;
import com.aulaquest.reporting.domain.port.StudentActivities;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La actividad de cada alumno, cargada por {@link ActivityRecorder}: suma, no retrocede y es de su organización. */
@IntegrationTest
class ActivityRecorderIT {

	private static final Instant LUNES = Instant.parse("2027-05-17T12:00:00Z");

	private final TestOrganizations organizations;
	private final ActivityRecorder recorder;
	private final StudentActivities activities;
	private final TransactionTemplate transaction;

	@Autowired
	ActivityRecorderIT(TestOrganizations organizations, ActivityRecorder recorder, StudentActivities activities,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.recorder = recorder;
		this.activities = activities;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void dos_organizaciones_con_la_misma_cohorte_inventada_ven_cada_una_lo_suyo() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		UUID cohorte = UUID.randomUUID();
		UUID alumno = UUID.randomUUID();

		TenantScope.run(a.id(), () -> {
			recorder.attempted(cohorte, alumno, LUNES);
			recorder.settled(cohorte, alumno, true, LUNES.plusSeconds(60));
		});
		TenantScope.run(b.id(), () -> {
			recorder.settled(cohorte, alumno, false, LUNES);
			recorder.settled(cohorte, alumno, false, LUNES);
			recorder.livesExhausted(cohorte, alumno, LUNES);
		});

		StudentActivity deA = de(a, cohorte, alumno);
		assertThat(List.of(deA.attempts(), deA.challengesPassed(), deA.challengesFailed(), deA.livesExhausted()))
				.containsExactly(1, 1, 0, 0);
		assertThat(deA.lastActivityAt()).isEqualTo(LUNES.plusSeconds(60));
		StudentActivity deB = de(b, cohorte, alumno);
		assertThat(List.of(deB.attempts(), deB.challengesPassed(), deB.challengesFailed(), deB.livesExhausted()))
				.containsExactly(0, 0, 2, 1);
		assertThat(TenantScope.call(a.id(), () -> activities.findByCohortId(cohorte))).hasSize(1);
		assertThat(TenantScope.call(organizations.create().id(), () -> activities.findByCohortId(cohorte))).isEmpty();
	}

	@Test
	void la_ultima_actividad_no_retrocede_con_un_evento_que_llega_tarde() {
		TestOrganization escuela = organizations.create();
		UUID cohorte = UUID.randomUUID();
		UUID alumno = UUID.randomUUID();

		TenantScope.run(escuela.id(), () -> {
			recorder.attempted(cohorte, alumno, LUNES.plus(3, ChronoUnit.DAYS));
			recorder.settled(cohorte, alumno, true, LUNES);
		});

		StudentActivity activity = de(escuela, cohorte, alumno);
		assertThat(activity.lastActivityAt()).isEqualTo(LUNES.plus(3, ChronoUnit.DAYS));
		assertThat(activity.challengesPassed()).isEqualTo(1);
	}

	@Test
	void diez_eventos_a_la_vez_del_mismo_alumno_nuevo_suman_diez() throws Exception {
		TestOrganization escuela = organizations.create();
		UUID cohorte = UUID.randomUUID();
		UUID alumno = UUID.randomUUID();

		ExecutorService pool = Executors.newFixedThreadPool(10);
		try {
			List<Future<?>> todos = new ArrayList<>();
			for (int i = 0; i < 10; i++) {
				Instant at = LUNES.plusSeconds(i);
				todos.add(pool.submit(() -> TenantScope.run(escuela.id(), () -> recorder.attempted(cohorte, alumno, at))));
			}
			for (Future<?> uno : todos) {
				uno.get();
			}
		} finally {
			pool.shutdownNow();
		}

		StudentActivity activity = de(escuela, cohorte, alumno);
		assertThat(activity.attempts()).isEqualTo(10);
		assertThat(activity.lastActivityAt()).isEqualTo(LUNES.plusSeconds(9));
	}

	/**
	 * Como lo llamará un oyente de la ola B: con una transacción de quien llama abierta. Otro evento
	 * crea la fila del alumno y no confirma hasta que esta llamada choque contra el índice único (o pase
	 * un segundo); la llamada reintenta y la transacción de afuera sigue sana.
	 */
	@Test
	void dentro_de_una_transaccion_abierta_el_reintento_funciona() throws Exception {
		TestOrganization escuela = organizations.create();
		UUID cohorte = UUID.randomUUID();
		UUID alumno = UUID.randomUUID();
		CountDownLatch creada = new CountDownLatch(1);
		CompletableFuture<Void> llamada = new CompletableFuture<>();
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> otro = hilos.submit(() -> TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> {
				StudentActivity nueva = new StudentActivity(cohorte, alumno, LUNES, Instant.now());
				nueva.attempted(LUNES, Instant.now());
				activities.saveAndFlush(nueva);
				creada.countDown();
				try {
					llamada.get(1, TimeUnit.SECONDS);
				} catch (TimeoutException esperado) {
					// La llamada está esperando el índice único: se confirma.
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			})));
			assertThat(creada.await(10, TimeUnit.SECONDS)).isTrue();
			hilos.submit(() -> {
				try {
					TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> {
						recorder.attempted(cohorte, alumno, LUNES.plusSeconds(1));
						assertThat(activities.findByCohortId(cohorte)).hasSize(1);
					}));
					llamada.complete(null);
				} catch (Throwable e) {
					llamada.completeExceptionally(e);
				}
			});
			otro.get(10, TimeUnit.SECONDS);
			llamada.get(10, TimeUnit.SECONDS);
		} finally {
			hilos.shutdownNow();
		}

		StudentActivity activity = de(escuela, cohorte, alumno);
		assertThat(activity.attempts()).isEqualTo(2);
		assertThat(activity.lastActivityAt()).isEqualTo(LUNES.plusSeconds(1));
	}

	/** Un oyente posterior al commit todavía tiene la transacción del evento atada al hilo: igual guarda. */
	@Test
	void llamado_despues_del_commit_de_otra_transaccion_guarda() {
		TestOrganization escuela = organizations.create();
		UUID cohorte = UUID.randomUUID();
		UUID alumno = UUID.randomUUID();

		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> TransactionSynchronizationManager
				.registerSynchronization(new TransactionSynchronization() {
					@Override
					public void afterCommit() {
						recorder.attempted(cohorte, alumno, LUNES);
					}
				})));

		assertThat(de(escuela, cohorte, alumno).attempts()).isEqualTo(1);
	}

	@Test
	void sin_organizacion_en_el_hilo_no_carga_nada() {
		assertThatThrownBy(() -> recorder.attempted(UUID.randomUUID(), UUID.randomUUID(), LUNES))
				.isInstanceOf(IllegalStateException.class);
	}

	private StudentActivity de(TestOrganization organization, UUID cohorte, UUID alumno) {
		return TenantScope.call(organization.id(), () -> activities.findByCohortIdAndAccountId(cohorte, alumno))
				.orElseThrow();
	}
}
