package com.aulaquest.challenges;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las carreras de abrir y de entregar (criterios 9 y 13), con hilos y transacciones reales. El test fuerza el
 * cruce: toma la fila del resultado del alumno (o la inserta sin confirmar) en su propia transacción, espera a
 * que los dos pedidos estén trabados en ella y recién ahí la suelta.
 */
@IntegrationTest
class IntentosConcurrentesIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	IntentosConcurrentesIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 9, la primera apertura: los dos chocan contra el único del resultado y el que pierde reintenta. */
	@Test
	void dos_primeras_aperturas_a_la_vez_dan_un_solo_intento_con_el_mismo_id() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of());

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(() -> {
			// Un resultado sin confirmar para el mismo alumno: los dos INSERT esperan el único.
			jdbc.update("""
					INSERT INTO challenges_result (id, organization_id, challenge_id, cohort_id, student_id, status, attempts,
					    last_attempt_at, updated_at)
					VALUES (gen_random_uuid(), ?, ?, ?, ?, 'IN_PROGRESS', 1, now(), now())""",
					curso.escuela().id(), desafio, curso.cohorte().id(), curso.alumnoId());
			return true;
		}, false, () -> abrir(curso.alumno(), desafio), () -> abrir(curso.alumno(), desafio));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactlyInAnyOrder(201, 200);
		assertThat(respuestas).extracting(r -> r.getResponseBody().get("id")).doesNotContainNull().containsOnly(
				respuestas.getFirst().getResponseBody().get("id"));
		assertThat(intentos(desafio)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM challenges_result WHERE challenge_id = ?", Integer.class,
				desafio)).isEqualTo(1);
	}

	/** Criterio 9 con una vida en juego: un solo intento abierto, el mismo id para los dos y una sola vida reservada. */
	@Test
	void dos_aperturas_a_la_vez_reservan_como_mucho_una_vida() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 0);
		intentar(curso.alumno(), desafio);

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(() -> tomarResultado(desafio), true,
				() -> abrir(curso.alumno(), desafio), () -> abrir(curso.alumno(), desafio));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactlyInAnyOrder(201, 200);
		assertThat(respuestas).extracting(r -> r.getResponseBody().get("id"))
				.containsOnly(respuestas.getFirst().getResponseBody().get("id"));
		assertThat(respuestas).allSatisfy(r -> assertThat(r.getResponseBody()).containsEntry("number", 2)
				.containsEntry("lifeAtStake", true));
		assertThat(intentos(desafio)).isEqualTo(2);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3)
				.containsEntry("reserved_lives", 1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 13, desaprobado con vida: se corrige una vez, los dos ven lo mismo y hay un solo asiento de vida. */
	@Test
	void dos_entregas_a_la_vez_corrigen_una_vez_y_pierden_una_sola_vida() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 0, 0);
		intentar(curso.alumno(), desafio);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(() -> tomarResultado(desafio), true,
				() -> entregar(curso.alumno(), intento), () -> entregar(curso.alumno(), intento));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactly(200, 200);
		assertThat(respuestas.get(0).getResponseBody()).isEqualTo(respuestas.get(1).getResponseBody())
				.containsEntry("status", "GRADED").containsEntry("passed", false).containsEntry("lifeLost", true);
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(2);
		assertThat(asientosDeVida(intento)).isEqualTo(1);
		assertThat(asientosDeMonedas(intento)).isZero();
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 2)
				.containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 13, aprobado: un solo asiento de monedas por intento. */
	@Test
	void dos_entregas_a_la_vez_pagan_una_sola_vez() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(() -> tomarResultado(desafio), true,
				() -> entregar(curso.alumno(), intento), () -> entregar(curso.alumno(), intento));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactly(200, 200);
		assertThat(respuestas.get(0).getResponseBody()).isEqualTo(respuestas.get(1).getResponseBody())
				.containsEntry("passed", true).containsEntry("coinsAwarded", 50);
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(1);
		assertThat(asientosDeMonedas(intento)).isEqualTo(1);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId()).get("balance").toString()).isEqualTo("50.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Toma (o inserta sin confirmar) lo que hace falta en una transacción del test, larga los dos pedidos, espera
	 * a que los dos estén trabados en {@code challenges_result} y suelta: confirma o deshace.
	 */
	private List<EntityExchangeResult<Map<String, Object>>> cruzar(Supplier<Boolean> tomar, boolean confirmar,
			Supplier<RestTestClient.ResponseSpec> uno, Supplier<RestTestClient.ResponseSpec> otro) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				tomar.get();
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				if (!confirmar) {
					tx.setRollbackOnly();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<EntityExchangeResult<Map<String, Object>>> a = hilos.submit(() -> uno.get().expectBody(MAPA).returnResult());
			Future<EntityExchangeResult<Map<String, Object>>> b = hilos.submit(() -> otro.get().expectBody(MAPA).returnResult());
			for (int i = 0; i < 200 && esperandoResultado() < 2; i++) {
				Thread.sleep(50);
			}
			assertThat(esperandoResultado()).as("los dos pedidos esperan la fila del resultado").isEqualTo(2);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			List<EntityExchangeResult<Map<String, Object>>> respuestas = new ArrayList<>();
			respuestas.add(a.get(20, TimeUnit.SECONDS));
			respuestas.add(b.get(20, TimeUnit.SECONDS));
			return respuestas;
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private Boolean tomarResultado(UUID desafio) {
		jdbc.queryForList("SELECT id FROM challenges_result WHERE challenge_id = ? FOR UPDATE", desafio);
		return true;
	}

	private int esperandoResultado() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%challenges_result%'", Integer.class);
	}

	private int intentos(UUID desafio) {
		return jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE challenge_id = ?", Integer.class, desafio);
	}

	private int asientosDeVida(UUID intento) {
		return jdbc.queryForObject("SELECT count(*) FROM economy_life_entry WHERE reference_id = ?", Integer.class, intento);
	}

	private int asientosDeMonedas(UUID intento) {
		return jdbc.queryForObject("SELECT count(*) FROM economy_coin_entry WHERE reference_id = ?", Integer.class, intento);
	}
}
