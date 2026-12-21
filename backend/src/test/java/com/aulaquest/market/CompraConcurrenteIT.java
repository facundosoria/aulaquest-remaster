package com.aulaquest.market;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.identity.application.AccountService;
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

import static com.aulaquest.market.Mercado.PROBLEM;
import static com.aulaquest.market.Mercado.comprar;
import static com.aulaquest.market.Mercado.cuenta;
import static com.aulaquest.market.Mercado.dar;
import static com.aulaquest.market.Mercado.escudo;
import static com.aulaquest.market.Mercado.stock;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compras a la vez (criterios 9 y 10, y la clave repetida a la vez). Un test que pasa porque los hilos no llegaron
 * a cruzarse no prueba nada: el test toma la fila por la que compiten en su propia transacción, espera a que los
 * pedidos queden trabados en ella y recién ahí la suelta.
 */
@IntegrationTest
class CompraConcurrenteIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final Mercado mercado;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	CompraConcurrenteIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.mercado = new Mercado(accounts, http);
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 9: la última unidad, dos alumnos a la vez. Se ordenan por el bloqueo de la oferta. */
	@Test
	void dos_alumnos_compran_la_ultima_unidad_a_la_vez_y_solo_uno_se_la_lleva() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		Mercado.Cuenta otro = mercado.alumno(curso, "Otro");
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		dar(curso.docente(), cohorte, otro.id(), 500);
		UUID oferta = escudo(curso, 350, 1);

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(
				"SELECT id FROM market_offer WHERE id = ? FOR UPDATE", oferta, Map.of("market_offer", 2),
				() -> pedir(comprar(curso.alumno(), cohorte, oferta, "ultima")),
				() -> pedir(comprar(otro.client(), cohorte, oferta, "ultima")));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactlyInAnyOrder(201, 409);
		assertThat(respuestas).filteredOn(r -> r.getStatus().value() == 409).singleElement()
				.satisfies(r -> assertThat(r.getResponseBody()).containsEntry("type", PROBLEM + "offer-unavailable")
						.containsEntry("reason", "SOLD_OUT"));
		assertThat(stock(jdbc, oferta)).containsEntry("available_stock", 0).containsEntry("units_sold", 1);
		assertThat(Mercado.cobros(jdbc, cohorte)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM market_order WHERE offer_id = ?", Integer.class, oferta))
				.isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/** Criterio 10: el mismo alumno, dos ofertas de 350 con 400 monedas. Se ordenan por el bloqueo de su cuenta. */
	@Test
	void el_mismo_alumno_compra_dos_ofertas_a_la_vez_sin_saldo_para_las_dos_y_el_saldo_nunca_es_negativo()
			throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 400);
		UUID una = escudo(curso, 350, 10);
		UUID otra = escudo(curso, 350, 10);
		UUID cuentaId = jdbc.queryForObject("SELECT id FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				UUID.class, cohorte, curso.alumnoId());

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(
				"SELECT id FROM economy_account WHERE id = ? FOR UPDATE", cuentaId, Map.of("economy_account", 2),
				() -> pedir(comprar(curso.alumno(), cohorte, una, "clave-a")),
				() -> pedir(comprar(curso.alumno(), cohorte, otra, "clave-b")));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactlyInAnyOrder(201, 409);
		assertThat(respuestas).filteredOn(r -> r.getStatus().value() == 409).singleElement()
				.satisfies(r -> assertThat(r.getResponseBody()).containsEntry("type", PROBLEM + "insufficient-funds"));
		assertThat(new BigDecimal(cuenta(jdbc, cohorte, curso.alumnoId()).get("balance").toString()))
				.isEqualByComparingTo("50");
		assertThat(jdbc.queryForObject("SELECT min(balance_after) FROM economy_coin_entry WHERE account_id = ?",
				BigDecimal.class, cuentaId)).isNotNegative();
		assertThat(Mercado.cobros(jdbc, cohorte)).isEqualTo(1);
		assertThat(Mercado.compras(jdbc, curso.alumnoId())).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT sum(units_sold) FROM market_offer WHERE id IN (?, ?)", Integer.class, una,
				otra)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/** Un doble clic: la misma clave y la misma oferta a la vez. El segundo devuelve la compra del primero (200). */
	@Test
	void la_misma_clave_a_la_vez_compra_una_sola_vez() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 1000);
		UUID oferta = escudo(curso, 350, 10);

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(
				"SELECT id FROM market_offer WHERE id = ? FOR UPDATE", oferta, Map.of("market_offer", 2),
				() -> pedir(comprar(curso.alumno(), cohorte, oferta, "doble-clic")),
				() -> pedir(comprar(curso.alumno(), cohorte, oferta, "doble-clic")));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactlyInAnyOrder(201, 200);
		assertThat(respuestas).extracting(r -> r.getResponseBody().get("id")).doesNotContainNull().hasSize(2)
				.containsOnly(respuestas.getFirst().getResponseBody().get("id"));
		assertThat(Mercado.cobros(jdbc, cohorte)).isEqualTo(1);
		assertThat(stock(jdbc, oferta)).containsEntry("available_stock", 9).containsEntry("units_sold", 1);
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/**
	 * El doble clic sobre la última unidad: el segundo no la ve agotada por su propio primer pedido, choca contra la
	 * clave y devuelve la compra (200).
	 */
	@Test
	void la_misma_clave_a_la_vez_sobre_la_ultima_unidad_devuelve_la_compra() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 1000);
		UUID oferta = escudo(curso, 350, 1);

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(
				"SELECT id FROM market_offer WHERE id = ? FOR UPDATE", oferta, Map.of("market_offer", 2),
				() -> pedir(comprar(curso.alumno(), cohorte, oferta, "doble-clic")),
				() -> pedir(comprar(curso.alumno(), cohorte, oferta, "doble-clic")));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactlyInAnyOrder(201, 200);
		assertThat(respuestas).extracting(r -> r.getResponseBody().get("id")).doesNotContainNull()
				.containsOnly(respuestas.getFirst().getResponseBody().get("id"));
		assertThat(Mercado.cobros(jdbc, cohorte)).isEqualTo(1);
		assertThat(stock(jdbc, oferta)).containsEntry("available_stock", 0).containsEntry("units_sold", 1);
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/**
	 * La misma clave a la vez con ofertas distintas: el segundo choca contra el único de la clave antes de cobrar,
	 * espera al primero y recibe 409 {@code conflict}, aunque le alcance el saldo.
	 */
	@Test
	void la_misma_clave_a_la_vez_con_otra_oferta_es_409_y_cobra_una_sola_vez() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 1000);
		UUID una = escudo(curso, 350, 10);
		UUID otra = escudo(curso, 300, 10);
		UUID cuentaId = jdbc.queryForObject("SELECT id FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				UUID.class, cohorte, curso.alumnoId());

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(
				"SELECT id FROM economy_account WHERE id = ? FOR UPDATE", cuentaId,
				Map.of("economy_account", 1, "market_order", 1),
				() -> pedir(comprar(curso.alumno(), cohorte, una, "misma")),
				() -> pedir(comprar(curso.alumno(), cohorte, otra, "misma")));

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactlyInAnyOrder(201, 409);
		assertThat(respuestas).filteredOn(r -> r.getStatus().value() == 409).singleElement()
				.satisfies(r -> assertThat(r.getResponseBody()).containsEntry("type", PROBLEM + "conflict"));
		assertThat(Mercado.cobros(jdbc, cohorte)).isEqualTo(1);
		assertThat(Mercado.compras(jdbc, curso.alumnoId())).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	private static EntityExchangeResult<Map<String, Object>> pedir(RestTestClient.ResponseSpec response) {
		return response.expectBody(MAPA).returnResult();
	}

	/**
	 * Toma la fila con {@code tomar} en una transacción del test, larga los pedidos, espera a que haya tantos pedidos
	 * trabados en cada tabla como dice {@code esperar} y suelta. Devuelve las respuestas en el orden de los pedidos.
	 */
	@SafeVarargs
	private <T> List<T> cruzar(String tomar, UUID fila, Map<String, Integer> esperar, Callable<T>... pedidos)
			throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(pedidos.length + 1);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(tomar, fila);
				tomada.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<T>> respuestas = new ArrayList<>();
			for (Callable<T> pedido : pedidos) {
				respuestas.add(hilos.submit(pedido));
			}
			for (int i = 0; i < 400 && !trabados(esperar); i++) {
				Thread.sleep(25);
			}
			assertThat(trabados(esperar)).as("los pedidos esperan " + esperar).isTrue();
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			List<T> resultado = new ArrayList<>();
			for (Future<T> respuesta : respuestas) {
				resultado.add(respuesta.get(30, TimeUnit.SECONDS));
			}
			return resultado;
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private boolean trabados(Map<String, Integer> esperar) {
		return esperar.entrySet().stream().allMatch(e -> jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity"
				+ " WHERE datname = current_database() AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class,
				"%" + e.getKey() + "%") >= e.getValue());
	}
}
