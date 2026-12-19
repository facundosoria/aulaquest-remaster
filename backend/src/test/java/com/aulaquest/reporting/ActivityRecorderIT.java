package com.aulaquest.reporting;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.application.ActivityRecorder;
import com.aulaquest.reporting.domain.StudentActivity;
import com.aulaquest.reporting.domain.port.StudentActivities;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La actividad de cada alumno, cargada por {@link ActivityRecorder}: suma, no retrocede y es de su organización. */
@IntegrationTest
class ActivityRecorderIT {

	private static final Instant LUNES = Instant.parse("2027-05-17T12:00:00Z");

	private final TestOrganizations organizations;
	private final ActivityRecorder recorder;
	private final StudentActivities activities;

	@Autowired
	ActivityRecorderIT(TestOrganizations organizations, ActivityRecorder recorder, StudentActivities activities) {
		this.organizations = organizations;
		this.recorder = recorder;
		this.activities = activities;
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
