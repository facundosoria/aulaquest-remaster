package com.aulaquest.theoretical;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Corregibles.foto;
import static com.aulaquest.theoretical.Corregibles.guardar;
import static org.assertj.core.api.Assertions.assertThat;

/** Lo que puede pasar entre guardar la nota y publicarla ({@code theoretical-correccion}, criterios 11 a 13). */
@IntegrationTest
class PublicarNotaIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	PublicarNotaIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	/** La publicación falla por una restricción puesta solo para este intento: como una caída entre las dos. */
	@Test
	void si_publicar_falla_la_nota_queda_guardada_y_el_mismo_guardado_la_publica() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = Corregibles.enCorreccion(curso, Map.of());
		jdbc.execute("ALTER TABLE challenges_attempt ADD CONSTRAINT falla_al_publicar CHECK (id <> '" + intento
				+ "' OR status = 'OPEN') NOT VALID");
		try {
			assertThat(guardar(curso.docente(), intento, 25, 25).returnResult().getStatus().isError()).isTrue();
		} finally {
			jdbc.execute("ALTER TABLE challenges_attempt DROP CONSTRAINT falla_al_publicar");
		}
		assertThat(jdbc.queryForMap("SELECT graded_at IS NOT NULL AS guardada, done_at IS NULL AS sin_publicar"
				+ " FROM theoretical_grading WHERE attempt_id = ?", intento)).containsEntry("guardada", true)
				.containsEntry("sin_publicar", true);
		assertThat(estado(intento)).isEqualTo("OPEN");
		problema(guardar(curso.docente(), intento, 1, 1), 409, "conflict");

		assertThat(body(guardar(curso.docente(), intento, 25, 25).expectStatus().isOk()))
				.containsEntry("outcome", "GRADED");

		assertThat(estado(intento)).isEqualTo("GRADED");
		assertThat(hecha(intento)).isTrue();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void corregir_despues_del_vencimiento_del_desafio_publica_igual() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = Corregibles.enCorreccion(curso,
				Map.of("dueAt", Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS).toString()));
		Timestamp ayer = Timestamp.from(Instant.now().minus(1, ChronoUnit.DAYS));
		for (String tabla : new String[] { "challenges_challenge", "challenges_version" }) {
			String columna = tabla.equals("challenges_challenge") ? "id" : "challenge_id";
			assertThat(jdbc.update("UPDATE " + tabla + " SET due_at = ? WHERE " + columna
					+ " = (SELECT challenge_id FROM challenges_attempt WHERE id = ?)", ayer, intento)).isEqualTo(1);
		}

		assertThat(body(guardar(curso.docente(), intento, 25, 25).expectStatus().isOk()))
				.containsEntry("outcome", "GRADED");
		assertThat(estado(intento)).isEqualTo("GRADED");
	}

	@Test
	void con_el_alumno_retirado_responde_cancelado_libera_la_vida_y_queda_hecha() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Corregibles.publicado(curso, Map.of("retries", 0));
		// El primero se desaprueba: el segundo pone una vida en juego.
		Desafios.intentar(curso.alumno(), desafio);
		UUID intento = Corregibles.entregado(curso, desafio);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("reserved_lives", 1);
		Desafios.retirar(curso.docente(), curso.inscripcion());

		for (int vez = 0; vez < 2; vez++) {
			assertThat(body(guardar(curso.docente(), intento, 25, 25).expectStatus().isOk()))
					.containsEntry("outcome", "CANCELLED");
		}

		assertThat(estado(intento)).isEqualTo("CANCELLED");
		assertThat(hecha(intento)).isTrue();
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("reserved_lives", 0)
				.containsEntry("lives", 3);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM economy_coin_entry WHERE reference_id = ?", Integer.class,
				intento)).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Retirado y el alumno vuelve a entregar antes: ya está cancelado, no hay nada que corregir. */
	@Test
	void sobre_un_intento_que_ya_se_cancelo_sin_corregir_es_409_y_no_escribe() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = Corregibles.enCorreccion(curso, Map.of());
		Desafios.retirar(curso.docente(), curso.inscripcion());
		Desafios.entregar(curso.alumno(), intento).expectStatus().isOk();
		String foto = foto(jdbc, intento);

		problema(guardar(curso.docente(), intento, 25, 25), 409, "conflict");

		assertThat(foto(jdbc, intento)).isEqualTo(foto);
	}

	private String estado(UUID intento) {
		return jdbc.queryForObject("SELECT status FROM challenges_attempt WHERE id = ?", String.class, intento);
	}

	private boolean hecha(UUID intento) {
		return jdbc.queryForObject("SELECT done_at IS NOT NULL FROM theoretical_grading WHERE attempt_id = ?",
				Boolean.class, intento);
	}
}
