package com.aulaquest.market;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.port.Offers;
import com.aulaquest.market.domain.port.RowLocks;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.market.Mercado.PROBLEM;
import static com.aulaquest.market.Mercado.comprar;
import static com.aulaquest.market.Mercado.dar;
import static com.aulaquest.market.Mercado.editar;
import static com.aulaquest.market.Mercado.escudo;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La hora y los valores compartidos se toman después del bloqueo ({@code AGENTS.md}, "Cómo se trabaja" n.º 10,
 * {@code carrera-sin-bloqueo}): el test toma una fila en su propia transacción, espera a que el pedido quede
 * trabado en ella, cambia lo que haga falta, deja pasar el tiempo y recién ahí la suelta. Lo que el pedido decide
 * con la hora o con el stock tiene que verse con lo de después de esperar.
 */
@IntegrationTest
class HoraDespuesDelBloqueoIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final Offers offers;
	private final RowLocks locks;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	HoraDespuesDelBloqueoIT(TestOrganizations organizations, Offers offers, RowLocks locks, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.offers = offers;
		this.locks = locks;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/**
	 * Editar con un vencimiento que era futuro al llegar el pedido, pero que pasa mientras espera la oferta: con la
	 * hora de después del bloqueo ya no es futuro, y es 400.
	 */
	@Test
	void una_edicion_que_espera_la_oferta_mientras_pasa_su_vencimiento_no_lo_acepta() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID oferta = escudo(curso, 350, 10);
		Instant vence = Instant.now().plusSeconds(2).truncatedTo(ChronoUnit.MICROS);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(oferta, vence, null,
				() -> editar(curso.docente(), curso.cohorte().id(), oferta, Map.of("expiresAt", vence.toString()))
						.expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("la edición espera la oferta antes del vencimiento").isBefore(vence);
		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(400);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "validation-error");
		assertThat(jdbc.queryForObject("SELECT expires_at FROM market_offer WHERE id = ?", Object.class, oferta)).isNull();
	}

	/**
	 * Criterio 4 con la carrera: la edición espera la oferta mientras se venden 3 de las 10. Con lo vendido de después
	 * del bloqueo, poner el total en 2 es 400 y la venta no se pisa.
	 */
	@Test
	void una_edicion_del_stock_que_espera_una_venta_la_cuenta() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID oferta = escudo(curso, 350, 10);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(oferta, Instant.now(),
				"UPDATE market_offer SET available_stock = 7, units_sold = 3 WHERE id = ?",
				() -> editar(curso.docente(), curso.cohorte().id(), oferta, Map.of("totalStock", 2))
						.expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(400);
		assertThat(Mercado.stock(jdbc, oferta)).containsEntry("total_stock", 10).containsEntry("available_stock", 7)
				.containsEntry("units_sold", 3);
	}

	/**
	 * El bloqueo relee la fila aunque la oferta ya esté cargada en la transacción: Hibernate devolvería la instancia
	 * con lo que tenía antes de esperar ({@code PLAN.md} §11 n.º 121).
	 */
	@Test
	void el_bloqueo_relee_la_oferta_aunque_ya_este_cargada() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID oferta = escudo(curso, 350, 10);
		ExecutorService otro = Executors.newSingleThreadExecutor();
		try {
			Map<String, Integer> visto = TenantScope.call(curso.escuela().id(), () -> transaction.execute(tx -> {
				Offer cargada = offers.findByIdAndCohortId(oferta, curso.cohorte().id()).orElseThrow();
				int antes = cargada.availableStock();
				// Otra transacción vende mientras tanto y confirma.
				try {
					otro.submit(() -> jdbc.update(
							"UPDATE market_offer SET available_stock = 7, units_sold = 3 WHERE id = ?", oferta))
							.get(10, TimeUnit.SECONDS);
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
				Offer bloqueada = locks.lockOffer(oferta).orElseThrow();
				return Map.of("antes", antes, "despues", bloqueada.availableStock(), "vendidas", bloqueada.unitsSold());
			}));
			assertThat(visto).containsEntry("antes", 10).containsEntry("despues", 7).containsEntry("vendidas", 3);
		} finally {
			otro.shutdownNow();
		}
	}

	/**
	 * Comprar una oferta que vence mientras el pedido espera su fila: la hora de después del bloqueo ya la ve
	 * vencida, y es 409 {@code EXPIRED}, sin cobro y sin compra.
	 */
	@Test
	void una_compra_que_espera_la_oferta_mientras_vence_no_la_vende() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID oferta = escudo(curso, 350, 10);
		Instant vence = venceEnUnRato(oferta);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(oferta, vence, null,
				() -> comprar(curso.alumno(), cohorte, oferta, "espera-oferta").expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("la compra espera la oferta antes del vencimiento").isBefore(vence);
		noVendio(trabado.respuesta(), "EXPIRED", curso, oferta);
	}

	/**
	 * Lo mismo esperando la cohorte ({@code confirmStudying} la toma para compartir después de la oferta): la hora
	 * se toma después de ese segundo bloqueo.
	 */
	@Test
	void una_compra_que_espera_la_cohorte_mientras_vence_la_oferta_no_la_vende() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID oferta = escudo(curso, 350, 10);
		Instant vence = venceEnUnRato(oferta);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(
				"SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE", cohorte, "courses_cohort", vence, null,
				() -> comprar(curso.alumno(), cohorte, oferta, "espera-cohorte").expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).isBefore(vence);
		noVendio(trabado.respuesta(), "EXPIRED", curso, oferta);
	}

	/**
	 * Lo mismo esperando la cuenta de {@code economy} en el cobro: la hora se vuelve a tomar después del último
	 * bloqueo, la oferta ya venció y el cobro se deshace con todo lo demás.
	 */
	@Test
	void una_compra_que_espera_la_cuenta_mientras_vence_la_oferta_no_cobra() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID oferta = escudo(curso, 350, 10);
		UUID cuenta = jdbc.queryForObject("SELECT id FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				UUID.class, cohorte, curso.alumnoId());
		Instant vence = venceEnUnRato(oferta);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(
				"SELECT id FROM economy_account WHERE id = ? FOR UPDATE", cuenta, "economy_account", vence, null,
				() -> comprar(curso.alumno(), cohorte, oferta, "espera-cuenta").expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).isBefore(vence);
		noVendio(trabado.respuesta(), "EXPIRED", curso, oferta);
	}

	/**
	 * La cohorte se archiva mientras la compra espera su fila: el estado se lee después del bloqueo y es 409
	 * {@code COHORT_NOT_ACTIVE}, aunque al llegar estuviera activa y el evento del archivo no llegue nunca.
	 */
	@Test
	void una_compra_que_espera_la_cohorte_mientras_se_archiva_no_vende() throws Exception {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID oferta = escudo(curso, 350, 10);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(
				"SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE", cohorte, "courses_cohort", Instant.now(),
				"UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?",
				() -> comprar(curso.alumno(), cohorte, oferta, "espera-archivo").expectBody(MAPA).returnResult());

		noVendio(trabado.respuesta(), "COHORT_NOT_ACTIVE", curso, oferta);
	}

	/** El vencimiento, puesto directo en la base a unos segundos: alcanza para que el pedido llegue antes. */
	private Instant venceEnUnRato(UUID oferta) {
		Instant vence = Instant.now().plusSeconds(2).truncatedTo(ChronoUnit.MICROS);
		jdbc.update("UPDATE market_offer SET expires_at = ? WHERE id = ?", Timestamp.from(vence), oferta);
		return vence;
	}

	private void noVendio(EntityExchangeResult<Map<String, Object>> respuesta, String razon, Mercado.Curso curso,
			UUID oferta) {
		UUID cohorte = curso.cohorte().id();
		assertThat(respuesta.getStatus().value()).isEqualTo(409);
		assertThat(respuesta.getResponseBody()).containsEntry("type", PROBLEM + "offer-unavailable")
				.containsEntry("reason", razon);
		assertThat(new BigDecimal(Mercado.cuenta(jdbc, cohorte, curso.alumnoId()).get("balance").toString()))
				.isEqualByComparingTo("500");
		assertThat(Mercado.cobros(jdbc, cohorte)).isZero();
		assertThat(Mercado.compras(jdbc, curso.alumnoId())).isZero();
		assertThat(Mercado.stock(jdbc, oferta)).containsEntry("available_stock", 10).containsEntry("units_sold", 0);
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/**
	 * Toma la fila de la oferta en una transacción del test, larga el pedido, espera a que esté trabado en
	 * {@code market_offer}, corre {@code cambio} (si hay) en la misma transacción, deja pasar el tiempo hasta
	 * {@code soltarDespuesDe} y suelta.
	 */
	private <T> Trabado<T> trabar(UUID oferta, Instant soltarDespuesDe, String cambio, Callable<T> pedido) throws Exception {
		return trabar("SELECT id FROM market_offer WHERE id = ? FOR UPDATE", oferta, "market_offer", soltarDespuesDe,
				cambio, pedido);
	}

	/** Lo mismo con otra fila: {@code tomar} la bloquea y {@code tabla} es donde el pedido queda esperando. */
	<T> Trabado<T> trabar(String tomar, UUID fila, String tabla, Instant soltarDespuesDe, String cambio,
			Callable<T> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch trabadoYa = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(tomar, fila);
				tomada.countDown();
				try {
					trabadoYa.await(20, TimeUnit.SECONDS);
					if (cambio != null) {
						jdbc.update(cambio, fila);
					}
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
			trabadoYa.countDown();
			Duration falta = Duration.between(Instant.now(), soltarDespuesDe);
			if (!falta.isNegative()) {
				Thread.sleep(falta.toMillis() + 200);
			}
			Instant soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return new Trabado<>(respuesta.get(20, TimeUnit.SECONDS), trabadoA, soltado);
		} finally {
			trabadoYa.countDown();
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	record Trabado<T>(T respuesta, Instant trabadoA, Instant soltado) {
	}

	private int esperando(String tabla) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%" + tabla + "%");
	}
}
