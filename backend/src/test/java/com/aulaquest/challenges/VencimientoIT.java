package com.aulaquest.challenges;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.application.AttemptExpirySweep;
import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.TestOrganization;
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
 * acceso a un intento vencido lo cierra igual que la tarea. Y el vencimiento de un intento en corrección
 * (criterio 33 de {@code practical}): ni la tarea ni el primer acceso lo toman.
 */
@IntegrationTest
class VencimientoIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final AttemptExpirySweep sweep;
	private final JdbcTemplate jdbc;
	private final ObjectProvider<ScheduledTaskHolder> schedulers;
	private final AttemptCompletion completion;

	@Autowired
	VencimientoIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, AttemptExpirySweep sweep,
			JdbcTemplate jdbc, ObjectProvider<ScheduledTaskHolder> schedulers, AttemptCompletion completion) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.sweep = sweep;
		this.jdbc = jdbc;
		this.schedulers = schedulers;
		this.completion = completion;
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

	/**
	 * Criterio 33 de {@code practical}: un intento entregado que espera su nota no vence. Pasada su hora, ni la
	 * tarea ni el primer acceso del alumno lo cierran ni vuelven a preguntarle al contenido.
	 */
	@Test
	void la_tarea_y_el_primer_acceso_no_toman_un_intento_en_correccion() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30), 70);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();
		vencer(intento);

		sweep.closeExpired(Instant.now().plus(2, ChronoUnit.MINUTES));
		assertThat(list(get(curso.alumno(), BASE + "/challenges/{id}/attempts/me", desafio))).singleElement()
				.satisfies(a -> assertThat(a).containsEntry("status", "OPEN").containsEntry("gradingPending", true));
		assertThat(body(get(curso.alumno(), BASE + "/attempts/{id}", intento))).containsEntry("status", "OPEN");
		// Abrir tampoco lo cierra para dar otro: devuelve el mismo.
		assertThat(body(abrir(curso.alumno(), desafio).expectStatus().isOk())).containsEntry("id", intento.toString());

		assertThat(pedido(intento)).containsEntry("status", "OPEN").containsEntry("grading_requested_by", "STUDENT");
		assertThat(contenido.programar(desafio).arranques()).hasSize(1);
		assertThat(contenido.programar(desafio).corregidos()).isZero();
	}

	/**
	 * Un intento vencido cuyo contenido todavía no tiene la nota queda en corrección, anotado como cerrado por su
	 * hora; la pasada siguiente no lo vuelve a tomar, y cuando la nota llega se cierra con {@code EXPIRY}.
	 */
	@Test
	void un_vencido_sin_la_nota_queda_en_correccion_y_se_cierra_por_EXPIRY_cuando_llega() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30), 70);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		// Vencido hace años y con la pasada puesta ahí: es el único que entra, y el conteo es solo el suyo.
		jdbc.update("UPDATE challenges_attempt SET expires_at = '2000-01-01T00:00:00Z' WHERE id = ?", intento);

		assertThat(sweep.closeExpired(Instant.parse("2000-01-02T00:00:00Z")))
				.as("el que queda en corrección no cuenta como cerrado").isZero();
		assertThat(pedido(intento)).containsEntry("status", "OPEN").containsEntry("grading_requested_by", "EXPIRY");
		sweep.closeExpired(Instant.now());
		assertThat(contenido.programar(desafio).arranques()).singleElement()
				.satisfies(a -> assertThat(a.by()).isEqualTo(ClosedBy.EXPIRY));

		TenantScope.run(escuela.id(), () -> completion.complete(intento));
		assertThat(body(get(curso.alumno(), BASE + "/attempts/{id}", intento))).containsEntry("status", "GRADED")
				.containsEntry("closedBy", "EXPIRY").containsEntry("score", 70.0).containsEntry("gradingPending", false);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * La pasada toma hasta 100 por organización, el que venció antes primero. Los intentos en corrección no entran
	 * en esa página: cien de ellos, vencidos antes, no le sacan el lugar a uno que sí hay que cerrar.
	 */
	@Test
	void cien_intentos_en_correccion_no_le_sacan_el_lugar_en_la_pasada_a_un_vencido() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30), 70);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		// Cien de otros alumnos del mismo desafío, entregados y esperando la nota desde antes.
		jdbc.update("""
				INSERT INTO challenges_attempt (id, organization_id, challenge_id, version_id, cohort_id, student_id, number,
				    status, life_at_stake, opened_at, expires_at, reward_coins, reward_xp_max, rewards_suppressed,
				    grading_requested_at, grading_requested_by)
				SELECT gen_random_uuid(), a.organization_id, a.challenge_id, a.version_id, a.cohort_id, gen_random_uuid(), 1,
				    'OPEN', false, now() - interval '2 hours', now() - interval '1 hour', 0, 0, false,
				    now() - interval '90 minutes', 'STUDENT'
				FROM challenges_attempt a, generate_series(1, 100) WHERE a.id = ?""", intento);
		vencer(intento);

		sweep.closeExpired(Instant.now().plus(2, ChronoUnit.MINUTES));

		assertThat(estado(intento)).isEqualTo("GRADED");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE challenge_id = ? AND status = 'OPEN'"
				+ " AND grading_requested_at IS NOT NULL", Integer.class, desafio)).isEqualTo(100);
	}

	private Map<String, Object> pedido(UUID intento) {
		return jdbc.queryForMap("SELECT status, grading_requested_by FROM challenges_attempt WHERE id = ?", intento);
	}
}
