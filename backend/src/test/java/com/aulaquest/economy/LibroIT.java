package com.aulaquest.economy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.economy.spi.CoinReceipt;
import com.aulaquest.economy.spi.EconomyAccounts;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import jakarta.persistence.EntityManager;
import org.hibernate.Session;
import org.hibernate.engine.spi.EntityKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.ajuste;
import static com.aulaquest.economy.Economia.body;
import static com.aulaquest.economy.Economia.en;
import static com.aulaquest.economy.EconomiaSpiIT.cobro;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El libro de monedas: el saldo nunca queda negativo, nadie cambia un asiento y una referencia se cobra una vez (criterios 5 a 10). */
@IntegrationTest
class LibroIT {

	private final TestOrganizations organizations;
	private final EconomyLedger ledger;
	private final EconomyAccounts accounts;
	private final Accounts cuentas;
	private final EntityManager entityManager;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final TransactionTemplate otraTransaccion;

	@Autowired
	LibroIT(TestOrganizations organizations, EconomyLedger ledger, EconomyAccounts accounts, Accounts cuentas,
			EntityManager entityManager, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.ledger = ledger;
		this.accounts = accounts;
		this.cuentas = cuentas;
		this.entityManager = entityManager;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.otraTransaccion = new TransactionTemplate(transactions);
		this.otraTransaccion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/** Criterio 6, por el ajuste y por el {@code spi}. */
	@Test
	void quitar_mas_de_lo_que_tiene_no_mueve_nada() {
		Escenario cien = conCien();
		int asientos = asientos(cien);

		// El único alumno se saltea: nadie lo recibe, 409 con el motivo.
		Map<String, Object> ajuste = body(ajuste(cien.docente(), cien.cohorte().id(), "DEBIT", 150, "LATE_SUBMISSION", null,
				List.of(cien.alumno())).expectStatus().isEqualTo(409));
		assertThat(ajuste).containsEntry("type", Economia.PROBLEM + "conflict");
		assertThat(ajuste.get("skipped")).isEqualTo(List.of(Map.of("studentId", cien.alumno().toString(), "reason",
				"INSUFFICIENT_FUNDS")));
		assertThatThrownBy(() -> en(cien.escuela().id(), transaction,
				() -> ledger.charge(cobro(cien.cohorte().id(), cien.alumno(), "150", UUID.randomUUID()))))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.INSUFFICIENT_FUNDS));

		assertThat(saldo(cien)).isEqualByComparingTo("100");
		assertThat(asientos(cien)).isEqualTo(asientos);
		EconomyInvariants.assertHold(jdbc, cien.cohorte().id());
	}

	/**
	 * Criterio 7. El primer cobro espera con la transacción abierta hasta que el segundo ya empezó: sin el
	 * bloqueo de la cuenta, el segundo leería 100 y pasarían los dos.
	 */
	@Test
	void dos_cobros_de_60_a_la_vez_sobre_100_pasa_uno() throws Exception {
		Escenario cien = conCien();
		CountDownLatch primeroCobro = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		List<Object> resultados = new ArrayList<>();
		try {
			Future<Object> primero = hilos.submit(() -> intento(() -> en(cien.escuela().id(), transaction, () -> {
				CoinReceipt recibo = ledger.charge(cobro(cien.cohorte().id(), cien.alumno(), "60", UUID.randomUUID()));
				primeroCobro.countDown();
				dormir(500);
				return recibo;
			})));
			assertThat(primeroCobro.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Object> segundo = hilos.submit(() -> intento(() -> en(cien.escuela().id(), transaction,
					() -> ledger.charge(cobro(cien.cohorte().id(), cien.alumno(), "60", UUID.randomUUID())))));
			resultados.add(primero.get(20, TimeUnit.SECONDS));
			resultados.add(segundo.get(20, TimeUnit.SECONDS));
		} finally {
			hilos.shutdownNow();
		}

		assertThat(resultados).filteredOn(CoinReceipt.class::isInstance).hasSize(1);
		assertThat(resultados).filteredOn(ProblemException.class::isInstance).singleElement()
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.INSUFFICIENT_FUNDS));
		assertThat(saldo(cien)).isEqualByComparingTo("40");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account a ON a.id ="
				+ " e.account_id WHERE a.cohort_id = ? AND e.type = 'PURCHASE_DEBIT'", Integer.class, cien.cohorte().id()))
				.isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, cien.cohorte().id());
	}

	/**
	 * Criterio 7 cuando quien cobra ya leyó la cuenta en su transacción: por el {@code spi}, que no deja la
	 * cuenta cargada, y con la entity cargada, que el bloqueo relee. Entre la lectura y el cobro, otro cobro
	 * de 60 se confirma en una transacción aparte: el de afuera tiene que ver 40 y no 100.
	 */
	@Test
	void un_cobro_relee_la_cuenta_aunque_quien_cobra_ya_la_haya_leido() {
		Escenario porElSpi = conCien();
		Object resultado = intento(() -> en(porElSpi.escuela().id(), transaction, () -> {
			assertThat(accounts.find(porElSpi.cohorte().id(), porElSpi.alumno()).orElseThrow().balance())
					.isEqualByComparingTo("100");
			assertThat(entityManager.unwrap(Session.class).getStatistics().getEntityKeys())
					.as("find no deja la cuenta cargada").noneMatch(key -> ((EntityKey) key).getEntityName().endsWith("Account"));
			otraTransaccion.execute(tx -> ledger.charge(cobro(porElSpi.cohorte().id(), porElSpi.alumno(), "60",
					UUID.randomUUID())));
			return ledger.charge(cobro(porElSpi.cohorte().id(), porElSpi.alumno(), "60", UUID.randomUUID()));
		}));
		assertThat(resultado).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.INSUFFICIENT_FUNDS));
		assertThat(saldo(porElSpi)).isEqualByComparingTo("40");
		EconomyInvariants.assertHold(jdbc, porElSpi.cohorte().id());

		Escenario cargada = conCien();
		Object otro = intento(() -> en(cargada.escuela().id(), transaction, () -> {
			assertThat(cuentas.findByCohortIdAndStudentId(cargada.cohorte().id(), cargada.alumno()).orElseThrow()
					.balance()).isEqualByComparingTo("100");
			otraTransaccion.execute(tx -> ledger.charge(cobro(cargada.cohorte().id(), cargada.alumno(), "60",
					UUID.randomUUID())));
			return ledger.charge(cobro(cargada.cohorte().id(), cargada.alumno(), "60", UUID.randomUUID()));
		}));
		assertThat(otro).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.INSUFFICIENT_FUNDS));
		assertThat(saldo(cargada)).isEqualByComparingTo("40");
		EconomyInvariants.assertHold(jdbc, cargada.cohorte().id());
	}

	/** Criterios 8 y 9: la base frena lo que se saltea las reglas. */
	@Test
	void la_base_rechaza_un_saldo_negativo_y_cambiar_o_borrar_un_asiento() {
		Escenario cien = conCien();
		UUID cuenta = jdbc.queryForObject("SELECT id FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				UUID.class, cien.cohorte().id(), cien.alumno());

		assertThatThrownBy(() -> jdbc.update("UPDATE economy_account SET balance = -1 WHERE id = ?", cuenta))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("economy_account_balance_check");
		assertThatThrownBy(() -> jdbc.update("UPDATE economy_account SET balance = 10000000000.00 WHERE id = ?", cuenta))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update("UPDATE economy_coin_entry SET amount = 1 WHERE account_id = ?", cuenta))
				.isInstanceOf(DataAccessException.class).hasMessageContaining("economy_coin_entry");
		assertThatThrownBy(() -> jdbc.update("DELETE FROM economy_coin_entry WHERE account_id = ?", cuenta))
				.isInstanceOf(DataAccessException.class).hasMessageContaining("economy_coin_entry");
		assertThatThrownBy(() -> jdbc.update("UPDATE economy_life_entry SET quantity = 9 WHERE account_id = ?", cuenta))
				.isInstanceOf(DataAccessException.class).hasMessageContaining("economy_life_entry");
		assertThatThrownBy(() -> jdbc.update("DELETE FROM economy_life_entry WHERE account_id = ?", cuenta))
				.isInstanceOf(DataAccessException.class).hasMessageContaining("economy_life_entry");

		assertThat(saldo(cien)).isEqualByComparingTo("100");
		EconomyInvariants.assertHold(jdbc, cien.cohorte().id());
	}

	/** Criterio 10: la misma referencia otra vez devuelve el mismo asiento; con otro monto, 409. */
	@Test
	void la_misma_referencia_se_cobra_una_sola_vez() {
		Escenario cien = conCien();
		UUID referencia = UUID.randomUUID();

		CoinReceipt primero = en(cien.escuela().id(), transaction,
				() -> ledger.charge(cobro(cien.cohorte().id(), cien.alumno(), "25", referencia)));
		CoinReceipt segundo = en(cien.escuela().id(), transaction,
				() -> ledger.charge(cobro(cien.cohorte().id(), cien.alumno(), "25.00", referencia)));

		assertThat(primero.repeated()).isFalse();
		assertThat(segundo.repeated()).isTrue();
		assertThat(segundo.entryId()).isEqualTo(primero.entryId());
		assertThat(segundo.balanceAfter()).isEqualByComparingTo("75");
		assertThatThrownBy(() -> en(cien.escuela().id(), transaction,
				() -> ledger.charge(cobro(cien.cohorte().id(), cien.alumno(), "26", referencia))))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
		assertThat(saldo(cien)).isEqualByComparingTo("75");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry WHERE reference_id = ?", Integer.class,
				referencia)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, cien.cohorte().id());
	}

	/** Un alumno validado con 100 monedas que le dio el docente. */
	private Escenario conCien() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID alumno = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		ajuste(docente, cohorte.id(), "CREDIT", 100, "CLASS_PARTICIPATION", null, List.of(alumno)).expectStatus()
				.isCreated();
		return new Escenario(escuela, docente, cohorte, alumno);
	}

	private record Escenario(TestOrganization escuela, RestTestClient docente, Economia.Cohorte cohorte, UUID alumno) {
	}

	private BigDecimal saldo(Escenario escenario) {
		return TenantScope.call(escenario.escuela().id(), () -> accounts.find(escenario.cohorte().id(), escenario.alumno()))
				.orElseThrow().balance();
	}

	private int asientos(Escenario escenario) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account a ON a.id = e.account_id"
				+ " WHERE a.cohort_id = ?", Integer.class, escenario.cohorte().id());
	}

	private static Object intento(java.util.concurrent.Callable<Object> trabajo) {
		try {
			return trabajo.call();
		} catch (Exception e) {
			return e;
		}
	}

	private static void dormir(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
