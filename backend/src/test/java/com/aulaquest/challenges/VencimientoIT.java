package com.aulaquest.challenges;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.application.AttemptExpirySweep;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * El vencimiento (criterios 15 y 16): la tarea se llama directo con la hora que elige el test; el primer
 * acceso a un intento vencido lo cierra igual que la tarea.
 */
@IntegrationTest
class VencimientoIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final AttemptExpirySweep sweep;
	private final JdbcTemplate jdbc;
	private final ObjectProvider<ScheduledTaskHolder> schedulers;

	@Autowired
	VencimientoIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, AttemptExpirySweep sweep,
			JdbcTemplate jdbc, ObjectProvider<ScheduledTaskHolder> schedulers) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.sweep = sweep;
		this.jdbc = jdbc;
		this.schedulers = schedulers;
	}

	/** Criterio 15. */
	@Test
	void la_tarea_corrige_con_lo_guardado_y_entregar_despues_devuelve_ese_resultado() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1), 70);
		Map<String, Object> abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		UUID intento = UUID.fromString((String) abierto.get("id"));
		Instant vence = Instant.parse((String) abierto.get("expiresAt"));
		assertThat(vence).isBetween(Instant.now().plusSeconds(30), Instant.now().plusSeconds(61));

		// Antes de la hora no lo toca; un segundo después, sí.
		sweep.closeExpired(vence.minusSeconds(1));
		assertThat(estado(intento)).isEqualTo("OPEN");
		assertThat(sweep.closeExpired(vence.plusSeconds(1))).isPositive();

		Map<String, Object> cerrado = body(get(curso.alumno(), BASE + "/attempts/{id}", intento).expectStatus().isOk());
		assertThat(cerrado).containsEntry("status", "GRADED").containsEntry("closedBy", "EXPIRY")
				.containsEntry("score", 70.0).containsEntry("passed", true).containsEntry("coinsAwarded", 50);
		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).isEqualTo(cerrado);
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Sin la tarea, el primer acceso del alumno lo cierra con lo guardado; abrir otro después da el 2. */
	@Test
	void el_primer_acceso_a_un_intento_vencido_lo_cierra() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1, "retries", 1), 30, 90);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		vencer(intento);

		assertThat(list(get(curso.alumno(), BASE + "/challenges/{id}/attempts/me", desafio))).singleElement()
				.satisfies(a -> assertThat(a).containsEntry("status", "GRADED").containsEntry("closedBy", "EXPIRY"));
		Map<String, Object> segundo = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(segundo).containsEntry("number", 2).containsEntry("status", "OPEN");

		UUID otro = UUID.fromString((String) segundo.get("id"));
		vencer(otro);
		// Entregarlo vencido: lo cierra el vencimiento, no el alumno.
		assertThat(body(entregar(curso.alumno(), otro).expectStatus().isOk())).containsEntry("closedBy", "EXPIRY")
				.containsEntry("score", 90.0);
	}

	/** Criterio 16, por la tarea: retirado, el intento se cancela sin nota y la vida se libera sin asiento. */
	@Test
	void un_alumno_retirado_con_una_vida_en_juego_queda_cancelado_al_vencer() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1), 0, 100);
		intentar(curso.alumno(), desafio);
		Map<String, Object> abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(abierto).containsEntry("lifeAtStake", true);
		UUID intento = UUID.fromString((String) abierto.get("id"));
		Desafios.retirar(curso.docente(), curso.inscripcion());

		sweep.closeExpired(Instant.now().plus(2, ChronoUnit.MINUTES));

		assertThat(jdbc.queryForMap("SELECT status, score, passed, closed_by FROM challenges_attempt WHERE id = ?", intento))
				.containsEntry("status", "CANCELLED").containsEntry("score", null).containsEntry("passed", null)
				.containsEntry("closed_by", "EXPIRY");
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 0);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM economy_life_entry WHERE reference_id = ?", Integer.class,
				intento)).isZero();
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 16, por la entrega: lo mismo. */
	@Test
	void un_alumno_retirado_que_entrega_queda_cancelado() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 0, 100);
		intentar(curso.alumno(), desafio);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Desafios.retirar(curso.docente(), curso.inscripcion());

		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("status", "CANCELLED")
				.containsEntry("closedBy", "STUDENT").containsEntry("score", null).containsEntry("lifeLost", null);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void la_tarea_queda_programada_cada_minuto() {
		assertThat(schedulers.stream().flatMap(holder -> holder.getScheduledTasks().stream())).anySatisfy(scheduled -> {
			assertThat(scheduled.getTask()).isInstanceOf(CronTask.class);
			assertThat(((CronTask) scheduled.getTask()).getExpression()).isEqualTo("0 * * * * *");
			assertThat(scheduled.toString()).contains("AttemptExpiryJob.closeExpired");
		});
	}

	private void vencer(UUID intento) {
		jdbc.update("UPDATE challenges_attempt SET expires_at = now() - interval '1 second' WHERE id = ?", intento);
	}

	private String estado(UUID intento) {
		return jdbc.queryForObject("SELECT status FROM challenges_attempt WHERE id = ?", String.class, intento);
	}
}
