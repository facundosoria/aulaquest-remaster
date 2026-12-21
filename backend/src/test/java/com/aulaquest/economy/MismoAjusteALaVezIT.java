package com.aulaquest.economy;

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

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.ajuste;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Dos pedidos a la vez con el mismo {@code grantId} y una cuenta en común ({@code idempotencia-con-huecos},
 * {@code AGENTS.md} n.º 10): el test toma la cuenta del alumno hasta que los dos ajustes la esperan y la
 * suelta. El segundo no mueve saldo: con los mismos datos devuelve lo del primero (200, repetido) y con
 * otros, 409. Antes del arreglo el segundo guardaba el ajuste con {@code merge} sobre la fila del primero y
 * movía saldo con el mismo id.
 */
@IntegrationTest
class MismoAjusteALaVezIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final Economia economia;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	MismoAjusteALaVezIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.economia = new Economia(accounts, http);
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Otro monto y otros alumnos con el mismo id: uno se aplica y el otro es 409, sin tocar a nadie. */
	@Test
	void el_mismo_id_a_la_vez_con_otros_datos_es_409_y_no_mueve_saldo() throws Exception {
		Curso curso = curso();
		UUID grantId = UUID.randomUUID();

		List<EntityExchangeResult<Map<String, Object>>> respuestas = aLaVez(curso,
				() -> ajuste(curso.docente(), curso.cohorte().id(), grantId, "CREDIT", 10, "CLASS_PARTICIPATION", null,
						List.of(curso.alumno())).expectBody(MAPA).returnResult(),
				() -> ajuste(curso.docente(), curso.cohorte().id(), grantId, "CREDIT", 20, "CLASS_PARTICIPATION", null,
						List.of(curso.alumno(), curso.otro())).expectBody(MAPA).returnResult());

		List<Integer> estados = respuestas.stream().map(r -> r.getStatus().value()).sorted().toList();
		assertThat(estados).as(String.valueOf(respuestas.stream().map(EntityExchangeResult::getResponseBody).toList()))
				.containsExactly(201, 409);
		EntityExchangeResult<Map<String, Object>> ganador = respuestas.stream()
				.filter(r -> r.getStatus().value() == 201).findFirst().orElseThrow();
		BigDecimal monto = new BigDecimal(String.valueOf(ganador.getResponseBody().get("amount")));
		int alumnos = ((List<?>) ganador.getResponseBody().get("applied")).size();

		assertThat(jdbc.queryForObject("SELECT amount FROM economy_coin_grant WHERE id = ?", BigDecimal.class, grantId))
				.isEqualByComparingTo(monto);
		List<BigDecimal> asientos = jdbc.queryForList("SELECT amount FROM economy_coin_entry WHERE reference_id = ?",
				BigDecimal.class, grantId);
		assertThat(asientos).as("un asiento por alumno del pedido que ganó").hasSize(alumnos)
				.allSatisfy(asiento -> assertThat(asiento).isEqualByComparingTo(monto));
		assertThat(saldo(curso, curso.alumno())).isEqualByComparingTo(monto);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El mismo crédito dos veces a la vez (doble clic): 201 y 200 repetido, un solo asiento. */
	@Test
	void el_mismo_credito_a_la_vez_devuelve_lo_del_primero() throws Exception {
		Curso curso = curso();
		UUID grantId = UUID.randomUUID();
		Callable<EntityExchangeResult<Map<String, Object>>> pedido = () -> ajuste(curso.docente(), curso.cohorte().id(),
				grantId, "CREDIT", 10, "CLASS_PARTICIPATION", null, List.of(curso.alumno())).expectBody(MAPA)
				.returnResult();

		List<EntityExchangeResult<Map<String, Object>>> respuestas = aLaVez(curso, pedido, pedido);

		assertThat(respuestas.stream().map(r -> r.getStatus().value()).sorted().toList())
				.as(String.valueOf(respuestas.stream().map(EntityExchangeResult::getResponseBody).toList()))
				.containsExactly(200, 201);
		assertThat(respuestas.stream().map(r -> r.getResponseBody().get("applied")).distinct().toList())
				.as("los dos informan el mismo asiento").hasSize(1);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry WHERE reference_id = ?", Integer.class,
				grantId)).isEqualTo(1);
		assertThat(saldo(curso, curso.alumno())).isEqualByComparingTo("10");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * El mismo débito dos veces a la vez: el segundo no descuenta otra vez ni pisa lo que quedó salteado. Con
	 * el saldo justo para uno, el segundo tampoco responde "ningún alumno recibió el ajuste".
	 */
	@Test
	void el_mismo_debito_a_la_vez_descuenta_una_sola_vez() throws Exception {
		Curso curso = curso();
		ajuste(curso.docente(), curso.cohorte().id(), "CREDIT", 30, "CLASS_PARTICIPATION", null,
				List.of(curso.alumno())).expectStatus().isCreated();
		UUID grantId = UUID.randomUUID();
		Callable<EntityExchangeResult<Map<String, Object>>> pedido = () -> ajuste(curso.docente(), curso.cohorte().id(),
				grantId, "DEBIT", 30, "LATE_SUBMISSION", null, List.of(curso.alumno(), curso.otro())).expectBody(MAPA)
				.returnResult();

		List<EntityExchangeResult<Map<String, Object>>> respuestas = aLaVez(curso, pedido, pedido);

		assertThat(respuestas.stream().map(r -> r.getStatus().value()).sorted().toList())
				.as(String.valueOf(respuestas.stream().map(EntityExchangeResult::getResponseBody).toList()))
				.containsExactly(200, 201);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry WHERE reference_id = ?", Integer.class,
				grantId)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT skipped FROM economy_coin_grant WHERE id = ?", String.class, grantId))
				.as("el otro alumno sigue salteado por falta de saldo").contains(curso.otro() + " INSUFFICIENT_FUNDS");
		assertThat(saldo(curso, curso.alumno())).isEqualByComparingTo("0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Toma la cuenta del alumno en una transacción del test, larga los dos pedidos, espera a que los dos estén
	 * trabados en {@code economy_account} y suelta.
	 */
	private List<EntityExchangeResult<Map<String, Object>>> aLaVez(Curso curso,
			Callable<EntityExchangeResult<Map<String, Object>>> uno,
			Callable<EntityExchangeResult<Map<String, Object>>> dos) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM economy_account WHERE cohort_id = ? AND student_id = ? FOR UPDATE",
						curso.cohorte().id(), curso.alumno());
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<EntityExchangeResult<Map<String, Object>>> primero = hilos.submit(uno);
			Future<EntityExchangeResult<Map<String, Object>>> segundo = hilos.submit(dos);
			for (int i = 0; i < 200 && esperando() < 2; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando()).as("los dos pedidos esperan la cuenta").isEqualTo(2);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			List<EntityExchangeResult<Map<String, Object>>> respuestas = new ArrayList<>();
			respuestas.add(primero.get(20, TimeUnit.SECONDS));
			respuestas.add(segundo.get(20, TimeUnit.SECONDS));
			return respuestas;
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%economy_account%");
	}

	private BigDecimal saldo(Curso curso, UUID alumno) {
		return jdbc.queryForObject("SELECT balance FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				BigDecimal.class, curso.cohorte().id(), alumno);
	}

	/** Una cohorte con dos alumnos validados: el de la organización y otro. */
	private Curso curso() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		Economia.Cuenta otro = economia.cuenta(escuela, Role.STUDENT, "Otro");
		Economia.validado(docente, otro.client(), cohorte, "2");
		return new Curso(docente, cohorte, escuela.user(Role.STUDENT).id(), otro.id());
	}

	private record Curso(RestTestClient docente, Economia.Cohorte cohorte, UUID alumno, UUID otro) {
	}
}
