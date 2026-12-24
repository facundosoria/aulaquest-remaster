package com.aulaquest.notifications.infrastructure;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * El oyente de una nota que cambió no lanza. Se lo llama directo: publicando el evento, Spring se traga lo que
 * lanza un oyente {@code AFTER_COMMIT} y el test no podría fallar.
 */
@IntegrationTest
class AttemptCorrectedListenerIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final ChallengeEvents listener;
	private final JdbcTemplate jdbc;

	@Autowired
	AttemptCorrectedListenerIT(TestOrganizations organizations, DesafiosIT.Contenido contenido,
			ChallengeEvents listener, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.listener = listener;
		this.jdbc = jdbc;
	}

	@Test
	void un_aviso_que_no_se_puede_guardar_no_le_lanza_a_quien_publico() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Desafios.publicado(curso, contenido, Map.of());
		UUID revision = UUID.randomUUID();
		// Sin alumno no hay a quién avisar: el aviso no se puede armar.
		AttemptCorrected sinAlumno = new AttemptCorrected(curso.escuela().id(), UUID.randomUUID(), revision,
				curso.cohorte().id(), desafio, null, false, Instant.now());

		assertThatCode(() -> listener.on(sinAlumno)).doesNotThrowAnyException();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications_notification WHERE reference_id = ?",
				Integer.class, revision)).isZero();
	}
}
