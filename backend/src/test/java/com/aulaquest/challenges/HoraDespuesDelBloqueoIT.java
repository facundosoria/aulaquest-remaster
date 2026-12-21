package com.aulaquest.challenges;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.application.AttemptExpirySweep;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.PROBLEM;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La hora se toma después del bloqueo ({@code AGENTS.md}, "Cómo se trabaja" n.º 10, {@code carrera-sin-bloqueo}):
 * el test toma la fila del resultado del alumno en su propia transacción, espera a que el pedido quede trabado en
 * ella, deja pasar el tiempo y recién ahí la suelta. Lo que el pedido decide con la hora tiene que verse con la
 * de después de esperar.
 */
@IntegrationTest
class HoraDespuesDelBloqueoIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final AttemptExpirySweep sweep;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	HoraDespuesDelBloqueoIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, AttemptExpirySweep sweep,
			JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.sweep = sweep;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/**
	 * Criterio 8, el desafío vencido, con la carrera de la revisión de 0e48a163 (hallazgo 1): la apertura espera el
	 * resultado mientras vence el desafío. No abre: 409 {@code challenge-not-open}, sin intento nuevo y sin vida
	 * reservada ni perdida.
	 */
	@Test
	void una_apertura_que_espera_el_resultado_mientras_vence_el_desafio_no_abre() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("dueAt", Instant.now().plus(1, ChronoUnit.DAYS).toString()), 0);
		intentar(curso.alumno(), desafio);
		// Con 0 reintentos, el intento 2 pondría una vida en juego. El vencimiento, en la hora de la JVM.
		Instant vence = Instant.now().plusSeconds(2).truncatedTo(ChronoUnit.MICROS);
		jdbc.update("UPDATE challenges_challenge SET due_at = ? WHERE id = ?", Timestamp.from(vence), desafio);
		jdbc.update("UPDATE challenges_version SET due_at = ? WHERE challenge_id = ?", Timestamp.from(vence), desafio);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(desafio, vence,
				() -> abrir(curso.alumno(), desafio).expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("la apertura espera el resultado antes del vencimiento").isBefore(vence);
		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "challenge-not-open");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE challenge_id = ?", Integer.class,
				desafio)).isEqualTo(1);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * La misma carrera un bloqueo más adelante: la apertura ya tiene el resultado y espera la cohorte (que bloquea
	 * para compartir antes de crear el intento) mientras vence el desafío. Tampoco abre.
	 */
	@Test
	void una_apertura_que_espera_la_cohorte_mientras_vence_el_desafio_no_abre() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("dueAt", Instant.now().plus(1, ChronoUnit.DAYS).toString()), 0);
		intentar(curso.alumno(), desafio);
		Instant vence = Instant.now().plusSeconds(2).truncatedTo(ChronoUnit.MICROS);
		jdbc.update("UPDATE challenges_challenge SET due_at = ? WHERE id = ?", Timestamp.from(vence), desafio);
		jdbc.update("UPDATE challenges_version SET due_at = ? WHERE challenge_id = ?", Timestamp.from(vence), desafio);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(
				"SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE", curso.cohorte().id(), "courses_cohort", vence,
				() -> abrir(curso.alumno(), desafio).expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("la apertura espera la cohorte antes del vencimiento").isBefore(vence);
		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(409);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "challenge-not-open");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE challenge_id = ?", Integer.class,
				desafio)).isEqualTo(1);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El cierre en el primer acceso a un intento vencido, si esperó el resultado, lleva la hora de después. */
	@Test
	void el_cierre_al_primer_acceso_que_espera_el_resultado_lleva_la_hora_de_despues_del_bloqueo() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1), 70);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		vencer(intento);

		Trabado<List<Map<String, Object>>> trabado = trabar(desafio, Instant.now().plusSeconds(1),
				() -> list(get(curso.alumno(), BASE + "/challenges/{id}/attempts/me", desafio).expectStatus().isOk()));

		assertThat(trabado.respuesta()).singleElement().satisfies(a -> assertThat(a).containsEntry("closedBy", "EXPIRY"));
		assertCerradoDespuesDe(intento, trabado.soltado());
	}

	/** La tarea de vencimiento, si esperó el resultado, cierra con la hora de después y no con la de la pasada. */
	@Test
	void la_tarea_que_espera_el_resultado_cierra_con_la_hora_de_despues_del_bloqueo() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 1), 70);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		vencer(intento);

		Trabado<Integer> trabado = trabar(desafio, Instant.now().plusSeconds(1), () -> sweep.closeExpired(Instant.now()));

		assertThat(trabado.respuesta()).isPositive();
		assertCerradoDespuesDe(intento, trabado.soltado());
	}

	private void assertCerradoDespuesDe(UUID intento, Instant soltado) {
		Map<String, Object> fila = jdbc.queryForMap("SELECT status, closed_by, closed_at FROM challenges_attempt WHERE id = ?",
				intento);
		assertThat(fila).containsEntry("status", "GRADED").containsEntry("closed_by", "EXPIRY");
		assertThat(((Timestamp) fila.get("closed_at")).toInstant()).as("la hora del cierre es la de después del bloqueo")
				.isAfterOrEqualTo(soltado);
	}

	/** Vencido en la hora de la JVM, que es la que usa la aplicación. */
	private void vencer(UUID intento) {
		jdbc.update("UPDATE challenges_attempt SET expires_at = ? WHERE id = ?",
				Timestamp.from(Instant.now().minusSeconds(5)), intento);
	}

	/**
	 * Toma la fila del resultado en una transacción del test, larga el pedido, espera a que esté trabado en
	 * {@code challenges_result}, deja pasar el tiempo hasta {@code soltarDespuesDe} y suelta.
	 */
	private <T> Trabado<T> trabar(UUID desafio, Instant soltarDespuesDe, Callable<T> pedido) throws Exception {
		return trabar("SELECT id FROM challenges_result WHERE challenge_id = ? FOR UPDATE", desafio, "challenges_result",
				soltarDespuesDe, pedido);
	}

	/** Lo mismo con otra fila: {@code tomar} la bloquea y {@code tabla} es donde el pedido queda esperando. */
	private <T> Trabado<T> trabar(String tomar, UUID fila, String tabla, Instant soltarDespuesDe, Callable<T> pedido)
			throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(tomar, fila);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> respuesta = hilos.submit(pedido);
			for (int i = 0; i < 200 && esperando(tabla) < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando(tabla)).as("el pedido espera la fila de " + tabla).isPositive();
			Instant trabadoA = Instant.now();
			Duration falta = Duration.between(Instant.now(), soltarDespuesDe);
			if (!falta.isNegative()) {
				Thread.sleep(falta.toMillis() + 200);
			}
			Instant soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return new Trabado<>(respuesta.get(20, TimeUnit.SECONDS), trabadoA, soltado);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private record Trabado<T>(T respuesta, Instant trabadoA, Instant soltado) {
	}

	private int esperando(String tabla) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%" + tabla + "%");
	}
}
