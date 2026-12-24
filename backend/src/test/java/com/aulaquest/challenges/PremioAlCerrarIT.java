package com.aulaquest.challenges;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El premio y la vida de un intento se deciden al cerrarlo ({@code docs/specs/challenges-notas/spec.md}, criterios 31
 * y 32, en lo que es de cerrar). Todavía no hay corrección: el cambio de la nota del otro intento y del resultado se
 * escribe en la base, como lo va a dejar.
 */
@IntegrationTest
class PremioAlCerrarIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	PremioAlCerrarIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 31: abrió con el desafío aprobado; si el otro se baja, este paga. */
	@Test
	void si_el_que_estaba_aprobado_se_bajo_el_abierto_que_aprueba_paga() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 80, 90);
		UUID primero = uuid(intentar(curso.alumno(), desafio));
		UUID segundo = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		bajar(primero, "0");

		Map<String, Object> cerrado = body(entregar(curso.alumno(), segundo).expectStatus().isOk());

		assertThat(cerrado).containsEntry("passed", true).containsEntry("coinsAwarded", 100)
				.containsEntry("xpAwarded", 225);
		// Quedaron 100 del primero (el test no se las sacó) más las 100 de este.
		assertThat(saldo(curso)).isEqualTo("200.00");
		assertThat(suprimido(segundo)).isFalse();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 31, lo otro: abrió con el desafío aprobado y no puso vida: desaprobar no le cuesta nada. */
	@Test
	void si_el_que_estaba_aprobado_se_bajo_el_abierto_que_desaprueba_no_pierde_una_vida() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 80, 10);
		UUID primero = uuid(intentar(curso.alumno(), desafio));
		UUID segundo = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		bajar(primero, "0");

		assertThat(body(entregar(curso.alumno(), segundo).expectStatus().isOk())).containsEntry("lifeAtStake", false)
				.containsEntry("lifeLost", false);

		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 32: arriesgó una vida y mientras tanto otro quedó aprobado: desaprobar no la pierde. */
	@Test
	void si_otro_se_subio_a_aprobado_el_abierto_que_desaprueba_no_pierde_la_vida() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 10, 20);
		UUID primero = uuid(intentar(curso.alumno(), desafio));
		UUID segundo = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("reserved_lives", 1);
		subir(primero);

		assertThat(body(entregar(curso.alumno(), segundo).expectStatus().isOk())).containsEntry("lifeAtStake", true)
				.containsEntry("lifeLost", false).containsEntry("passed", false);

		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 0);
		assertThat(jdbc.queryForObject("SELECT release_reason FROM economy_life_hold WHERE attempt_id = ?", String.class,
				segundo)).isEqualTo("ALREADY_PASSED");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 32, lo otro: si aprueba, no paga ni da XP. */
	@Test
	void si_otro_se_subio_a_aprobado_el_abierto_que_aprueba_no_paga() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 10, 90);
		UUID primero = uuid(intentar(curso.alumno(), desafio));
		UUID segundo = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		subir(primero);

		assertThat(body(entregar(curso.alumno(), segundo).expectStatus().isOk())).containsEntry("passed", true)
				.containsEntry("coinsAwarded", 0).containsEntry("xpAwarded", 0);

		assertThat(saldo(curso)).isEqualTo("0.00");
		assertThat(suprimido(segundo)).isTrue();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Uno de recuperación aprobado no es "el desafío ya aprobado" para el premio: el normal cobra igual. */
	@Test
	void uno_de_recuperacion_aprobado_no_le_quita_el_premio_a_uno_normal() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 10, 90);
		UUID primero = uuid(intentar(curso.alumno(), desafio));
		UUID segundo = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		subir(primero);
		assertThat(jdbc.update("UPDATE challenges_attempt SET kind = 'RECOVERY', life_at_stake = false, reward_coins = 0,"
				+ " reward_xp_max = 0, xp_awarded = 0 WHERE id = ?", primero)).isEqualTo(1);

		assertThat(body(entregar(curso.alumno(), segundo).expectStatus().isOk())).containsEntry("coinsAwarded", 100);

		assertThat(suprimido(segundo)).isFalse();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Uno de recuperación no mira los demás: cierra igual aunque un normal ya esté aprobado. */
	@Test
	void uno_de_recuperacion_cierra_con_el_desafio_ya_aprobado_por_uno_normal() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 80, 90);
		intentar(curso.alumno(), desafio);
		UUID segundo = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(jdbc.update("UPDATE challenges_attempt SET kind = 'RECOVERY', life_at_stake = false, reward_coins = 0,"
				+ " reward_xp_max = 0 WHERE id = ?", segundo)).isEqualTo(1);

		assertThat(body(entregar(curso.alumno(), segundo).expectStatus().isOk())).containsEntry("passed", true)
				.containsEntry("coinsAwarded", 0);

		assertThat(suprimido(segundo)).isFalse();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Lo que no se le pudo sacar a otro intento se resta del premio de este, sin centavos. */
	@Test
	void el_premio_descuenta_lo_no_recuperado_de_los_otros() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 80, 90);
		UUID primero = uuid(intentar(curso.alumno(), desafio));
		bajar(primero, "69.50");

		assertThat(intentar(curso.alumno(), desafio)).containsEntry("coinsAwarded", 30);

		assertThat(saldo(curso)).isEqualTo("130.00");
		assertThat(jdbc.queryForObject("SELECT unrecovered_coins::text || ' ' || revision FROM challenges_attempt"
				+ " WHERE id = ?", String.class, primero)).isEqualTo("69.50 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El cierre espera el resultado y decide con lo que quedó después: el cambio que llegó en el medio cuenta. */
	@Test
	void decide_con_lo_que_dejo_quien_tenia_el_resultado() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 10, 90);
		UUID primero = uuid(intentar(curso.alumno(), desafio));
		UUID segundo = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		CountDownLatch tomado = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		int[] freno = new int[1];
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> cambio = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM challenges_result WHERE challenge_id = ? FOR UPDATE", desafio);
				freno[0] = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
				tomado.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				subir(primero);
			}));
			assertThat(tomado.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Map<String, Object>> entrega = hilos
					.submit(() -> body(entregar(curso.alumno(), segundo).expectStatus().isOk()));
			int esperan = 0;
			for (int i = 0; i < 200 && esperan == 0; i++) {
				Thread.sleep(25);
				esperan = jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))",
						Integer.class, freno[0]);
			}
			assertThat(esperan).isPositive();
			soltar.countDown();
			cambio.get(10, TimeUnit.SECONDS);

			assertThat(entrega.get(20, TimeUnit.SECONDS)).containsEntry("coinsAwarded", 0);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
		assertThat(saldo(curso)).isEqualTo("0.00");
	}

	@Test
	void el_historial_de_revisiones_no_se_cambia_ni_se_borra() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = uuid(intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 80)));
		UUID revision = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO challenges_grade_revision (id, organization_id, request_id, attempt_id, number, kind, reason,
				    score_before, score_after, passed_before, passed_after, xp_before, xp_after, coins_moved,
				    coins_not_recovered, lives_moved, result_status, other_passed_attempt, created_by, created_at)
				VALUES (?, ?, gen_random_uuid(), ?, 1, 'CORRECTION', 'prueba', 80, 40, true, false, 200, 0, 0, 0, 0,
				    'IN_PROGRESS', false, gen_random_uuid(), now())""", revision, curso.escuela().id(), intento);

		assertThatThrownBy(() -> jdbc.update("UPDATE challenges_grade_revision SET reason = 'otra' WHERE id = ?", revision))
				.isInstanceOf(DataAccessException.class).hasMessageContaining("no se cambia ni se borra");
		assertThatThrownBy(() -> jdbc.update("DELETE FROM challenges_grade_revision WHERE id = ?", revision))
				.isInstanceOf(DataAccessException.class).hasMessageContaining("no se cambia ni se borra");
	}

	/** Lo que va a dejar una corrección a desaprobado: el intento, con lo que no se le pudo sacar, y el resultado. */
	private void bajar(UUID intento, String noRecuperado) {
		assertThat(jdbc.update("UPDATE challenges_attempt SET passed = false, score = 40, xp_awarded = 0,"
				+ " unrecovered_coins = CAST(? AS numeric) WHERE id = ?", noRecuperado, intento)).isEqualTo(1);
		assertThat(jdbc.update("UPDATE challenges_result SET status = 'IN_PROGRESS', first_passed_at = NULL,"
				+ " counted_score = 40 WHERE counted_attempt_id = ?", intento)).isEqualTo(1);
	}

	/** Lo que va a dejar una corrección a aprobado. */
	private void subir(UUID intento) {
		assertThat(jdbc.update("UPDATE challenges_attempt SET passed = true, score = 80 WHERE id = ?", intento))
				.isEqualTo(1);
		assertThat(jdbc.update("UPDATE challenges_result SET status = 'PASSED', first_passed_at = now(),"
				+ " counted_score = 80 WHERE counted_attempt_id = ?", intento)).isEqualTo(1);
	}

	private String saldo(Desafios.Curso curso) {
		return cuenta(jdbc, curso.cohorte().id(), curso.alumnoId()).get("balance").toString();
	}

	private boolean suprimido(UUID intento) {
		return jdbc.queryForObject("SELECT rewards_suppressed FROM challenges_attempt WHERE id = ?", Boolean.class,
				intento);
	}

	private static UUID uuid(Map<String, Object> intento) {
		return UUID.fromString((String) intento.get("id"));
	}
}
