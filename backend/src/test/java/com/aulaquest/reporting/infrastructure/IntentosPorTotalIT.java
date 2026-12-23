package com.aulaquest.reporting.infrastructure;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeResults;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.event.AttemptGraded;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.application.ActivityRecorder;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los intentos del alumno son el total que dice {@code challenges}, no una suma de avisos. */
@IntegrationTest
class IntentosPorTotalIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final ActivityRecorder recorder;
	private final ChallengeResults results;
	private final ApplicationEventPublisher events;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	IntentosPorTotalIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, ActivityRecorder recorder,
			ChallengeResults results, ApplicationEventPublisher events, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.recorder = recorder;
		this.results = results;
		this.events = events;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void un_aviso_perdido_se_recupera_con_el_siguiente_y_repetirlo_no_cambia_nada() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 10, 90);
		intentar(curso.alumno(), desafio);
		intentar(curso.alumno(), desafio);
		// Uno de los dos es de recuperación: está en el total igual.
		jdbc.update("""
				UPDATE challenges_attempt SET kind = 'RECOVERY', life_at_stake = false, reward_coins = 0, reward_xp_max = 0,
				coins_awarded = 0, xp_awarded = 0 WHERE cohort_id = ? AND number = 2""",
				curso.cohorte().id());
		perderLosAvisos(curso);

		AttemptGraded siguiente = new AttemptGraded(curso.escuela().id(), curso.cohorte().id(), desafio,
				UUID.randomUUID(), curso.alumnoId(), 2, ChallengeKind.THEORETICAL, BigDecimal.TEN, true,
				ClosedBy.STUDENT, 0, 0, false, AttemptKind.NORMAL, false, Instant.now());
		publicar(curso, siguiente);
		assertThat(intentos(curso)).isEqualTo(2);
		publicar(curso, siguiente);
		assertThat(intentos(curso)).isEqualTo(2);

		// También lo recupera abrir otro desafío, y el intento abierto no cuenta.
		perderLosAvisos(curso);
		abrir(curso.alumno(), publicado(curso, contenido, Map.of())).expectStatus().isCreated();
		assertThat(intentos(curso)).isEqualTo(2);
	}

	/** El de un alumno retirado con un intento abierto queda cancelado: al volver, no hubo intento. */
	@Test
	void un_intento_cancelado_no_cuenta() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		abrir(curso.alumno(), publicado(curso, contenido, Map.of())).expectStatus().isCreated();
		jdbc.update("""
				UPDATE challenges_attempt SET status = 'CANCELLED', closed_at = now(), closed_by = 'STUDENT'
				WHERE cohort_id = ?""", curso.cohorte().id());

		assertThat(total(curso.escuela().id(), curso.cohorte().id(), curso.alumnoId())).isZero();
	}

	/** Si se perdió el aviso del intento, el del cambio de resultado del mismo cierre trae el total. */
	@Test
	void un_cambio_de_resultado_tambien_recupera_los_intentos() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 10));
		perderLosAvisos(curso);

		TenantScope.run(curso.escuela().id(),
				() -> recorder.resultsChanged(curso.cohorte().id(), curso.alumnoId(), Instant.now()));

		assertThat(intentos(curso)).isEqualTo(1);
	}

	/** El intento pasa a ser del alumno mientras el aviso espera la fila: leer antes del bloqueo no lo ve. */
	@Test
	void el_total_se_lee_despues_de_esperar_la_fila() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 10));
		jdbc.update("UPDATE challenges_attempt SET student_id = ? WHERE cohort_id = ?", UUID.randomUUID(),
				curso.cohorte().id());
		perderLosAvisos(curso);
		ExecutorService hilo = Executors.newSingleThreadExecutor();
		try {
			Future<?> espera = transaction.execute(tx -> {
				jdbc.queryForList("SELECT id FROM reporting_student_activity WHERE cohort_id = ? FOR UPDATE",
						curso.cohorte().id());
				Future<?> llamada = hilo.submit(() -> TenantScope.run(curso.escuela().id(), () -> recorder
						.attempted(curso.cohorte().id(), curso.alumnoId(), UUID.randomUUID(), Instant.now())));
				assertThatThrownBy(() -> llamada.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
				jdbc.update("UPDATE challenges_attempt SET student_id = ? WHERE cohort_id = ?", curso.alumnoId(),
						curso.cohorte().id());
				return llamada;
			});
			espera.get(10, TimeUnit.SECONDS);
		} finally {
			hilo.shutdownNow();
		}

		assertThat(intentos(curso)).isEqualTo(1);
	}

	@Test
	void el_total_es_de_la_organizacion_la_cohorte_y_el_alumno() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 10));
		UUID escuela = curso.escuela().id();
		UUID cohorte = curso.cohorte().id();

		assertThat(total(escuela, cohorte, curso.alumnoId())).isEqualTo(1);
		assertThat(total(organizations.create().id(), cohorte, curso.alumnoId())).isZero();
		assertThat(total(escuela, UUID.randomUUID(), curso.alumnoId())).isZero();
		assertThat(total(escuela, cohorte, UUID.randomUUID())).isZero();
	}

	private int total(UUID escuela, UUID cohorte, UUID alumno) {
		return TenantScope.call(escuela, () -> results.gradedAttempts(cohorte, alumno));
	}

	private void perderLosAvisos(Desafios.Curso curso) {
		jdbc.update("UPDATE reporting_student_activity SET attempts = 0 WHERE cohort_id = ?", curso.cohorte().id());
	}

	private int intentos(Desafios.Curso curso) {
		return jdbc.queryForObject("SELECT attempts FROM reporting_student_activity WHERE cohort_id = ?",
				Integer.class, curso.cohorte().id());
	}

	private void publicar(Desafios.Curso curso, Object evento) {
		TenantScope.run(curso.escuela().id(), () -> transaction.executeWithoutResult(tx -> events.publishEvent(evento)));
	}
}
