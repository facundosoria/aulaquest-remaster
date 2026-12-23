package com.aulaquest.challenges;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.application.AttemptExpirySweep;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static com.aulaquest.challenges.Desafios.COURSES;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.post;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/** Los intentos de quien vuelve de un retiro (criterio 28 de {@code courses}). */
@IntegrationTest
class ReinscripcionIntentosIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final AttemptExpirySweep sweep;
	private final JdbcTemplate jdbc;

	@Autowired
	ReinscripcionIntentosIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, AttemptExpirySweep sweep,
			JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.sweep = sweep;
		this.jdbc = jdbc;
	}

	@Test
	void el_cancelado_no_revive_y_el_premio_no_se_paga_dos_veces() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1, "coins", 50), 100, 100);
		UUID cancelado = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Desafios.retirar(curso.docente(), curso.inscripcion());
		sweep.closeExpired(Instant.now().plus(2, ChronoUnit.MINUTES));
		volver(curso);

		assertThat(body(entregar(curso.alumno(), cancelado).expectStatus().isOk())).containsEntry("status", "CANCELLED")
				.containsEntry("score", null);
		assertThat(intentar(curso.alumno(), desafio)).containsEntry("number", 2).containsEntry("coinsAwarded", 50);

		Desafios.retirar(curso.docente(), curso.inscripcion());
		volver(curso);
		assertThat(intentar(curso.alumno(), desafio)).containsEntry("number", 3).containsEntry("coinsAwarded", 0);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account a"
				+ " ON a.id = e.account_id WHERE a.cohort_id = ? AND e.type = 'CHALLENGE_CREDIT'", Long.class,
				curso.cohorte().id())).isEqualTo(1);
	}

	private static void volver(Desafios.Curso curso) {
		post(curso.docente(), COURSES + "/enrollments/{id}/reactivate", Map.of(), curso.inscripcion()).expectStatus()
				.isOk();
	}
}
