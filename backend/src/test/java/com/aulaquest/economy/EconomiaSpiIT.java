package com.aulaquest.economy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.aulaquest.economy.spi.AccountView;
import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.Charge;
import com.aulaquest.economy.spi.ChargeKind;
import com.aulaquest.economy.spi.CoinReceipt;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.economy.spi.EconomyAccounts;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.ItemDelivery;
import com.aulaquest.economy.spi.ItemKind;
import com.aulaquest.economy.spi.ItemReceipt;
import com.aulaquest.economy.spi.LivesPurchase;
import com.aulaquest.economy.spi.LivesReceipt;
import com.aulaquest.economy.spi.event.CoinsMoved;
import com.aulaquest.economy.spi.event.LivesExhausted;
import com.aulaquest.economy.spi.event.LivesMoved;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.BASE;
import static com.aulaquest.economy.Economia.ajuste;
import static com.aulaquest.economy.Economia.en;
import static com.aulaquest.economy.Economia.get;
import static com.aulaquest.economy.Economia.items;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El {@code spi} como lo usan {@code market} y {@code challenges}: ítems, vidas compradas y la transacción de quien llama (criterios 17 a 19). */
@IntegrationTest
public class EconomiaSpiIT {

	private final TestOrganizations organizations;
	private final EconomyLedger ledger;
	private final EconomyAccounts accounts;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final Oyente oyente;

	@Autowired
	EconomiaSpiIT(TestOrganizations organizations, EconomyLedger ledger, EconomyAccounts accounts, JdbcTemplate jdbc,
			PlatformTransactionManager transactions, Oyente oyente) {
		this.organizations = organizations;
		this.ledger = ledger;
		this.accounts = accounts;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.oyente = oyente;
	}

	/** Criterio 17. */
	@Test
	void un_item_entregado_se_ve_en_el_inventario_y_la_misma_orden_no_lo_repite() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, alumno, cohorte, "1");
		UUID ordenEscudo = UUID.randomUUID();
		ItemDelivery escudo = new ItemDelivery(cohorte.id(), alumnoId, ordenEscudo, ItemKind.SHIELD, "  Escudo  ", 2, null,
				null, ChallengeScope.ALL, false, ConsumptionRule.CONSUME_ON_PASS_ONLY);
		ItemDelivery impulso = new ItemDelivery(cohorte.id(), alumnoId, UUID.randomUUID(), ItemKind.BOOST_XP, "Impulso",
				null, 60, new BigDecimal("1.50"), ChallengeScope.THEORETICAL_ONLY, true, null);

		ItemReceipt primero = en(escuela.id(), transaction, () -> ledger.deliverItem(escudo));
		ItemReceipt otraVez = en(escuela.id(), transaction, () -> ledger.deliverItem(escudo));
		en(escuela.id(), transaction, () -> ledger.deliverItem(impulso));

		assertThat(primero.repeated()).isFalse();
		assertThat(otraVez.itemId()).isEqualTo(primero.itemId());
		assertThat(otraVez.repeated()).isTrue();
		List<Map<String, Object>> inventario = items(get(alumno, BASE + "/accounts/me/items", cohorte.id())
				.expectStatus().isOk());
		assertThat(inventario).hasSize(2);
		assertThat(inventario).filteredOn(item -> item.get("id").equals(primero.itemId().toString())).singleElement()
				.satisfies(item -> assertThat(item).containsEntry("itemType", "SHIELD").containsEntry("effect", "ABSORB_FAILURE")
						.containsEntry("name", "Escudo").containsEntry("uses", 2).containsEntry("remainingUses", 2)
						.containsEntry("durationMinutes", null).containsEntry("status", "AVAILABLE")
						.containsEntry("orderId", ordenEscudo.toString()));
		assertThat(inventario).filteredOn(item -> "BOOST_XP".equals(item.get("itemType"))).singleElement()
				.satisfies(item -> assertThat(item).containsEntry("durationMinutes", 60).containsEntry("uses", null)
						.containsEntry("challengeScope", "THEORETICAL_ONLY").containsEntry("usableInExams", true));
		// Un ítem que no cumple sus reglas no entra.
		ItemDelivery sinCargasNiDuracion = new ItemDelivery(cohorte.id(), alumnoId, UUID.randomUUID(), ItemKind.SHIELD,
				"Malo", null, null, null, ChallengeScope.ALL, false, null);
		assertThatThrownBy(() -> en(escuela.id(), transaction, () -> ledger.deliverItem(sinCargasNiDuracion)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	/** Criterio 18: en modo compra entran todas o ninguna. */
	@Test
	void las_vidas_compradas_no_pasan_el_maximo_de_par_12() {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, 1, 3);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");

		LivesReceipt dos = en(escuela.id(), transaction,
				() -> ledger.creditPurchasedLives(new LivesPurchase(cohorte.id(), alumnoId, 2, UUID.randomUUID())));
		assertThat(dos.livesAfter()).isEqualTo(3);
		assertThat(jdbc.queryForObject("SELECT quantity FROM economy_life_entry WHERE id = ?", Integer.class, dos.entryId()))
				.isEqualTo(2);
		assertThat(jdbc.queryForObject("SELECT type FROM economy_life_entry WHERE id = ?", String.class, dos.entryId()))
				.isEqualTo("PURCHASE_CREDIT");

		assertThatThrownBy(() -> en(escuela.id(), transaction,
				() -> ledger.creditPurchasedLives(new LivesPurchase(cohorte.id(), alumnoId, 1, UUID.randomUUID()))))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.LIFE_CAP_REACHED));
		AccountView cuenta = TenantScope.call(escuela.id(), () -> accounts.find(cohorte.id(), alumnoId)).orElseThrow();
		assertThat(cuenta.lives()).isEqualTo(3);
		assertThat(cuenta.maxLives()).isEqualTo(3);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_life_entry e JOIN economy_account a"
				+ " ON a.id = e.account_id WHERE a.cohort_id = ?", Integer.class, cohorte.id())).isEqualTo(2);
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/**
	 * Como la decisión 112: la misma referencia con otra cantidad de vidas es 409 y no acredita nada; con
	 * la misma, devuelve el asiento.
	 */
	@Test
	void las_vidas_con_la_misma_referencia_y_otra_cantidad_no_se_acreditan() {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, 1, 10);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		UUID referencia = UUID.randomUUID();

		LivesReceipt una = en(escuela.id(), transaction,
				() -> ledger.creditPurchasedLives(new LivesPurchase(cohorte.id(), alumnoId, 1, referencia)));
		assertThatThrownBy(() -> en(escuela.id(), transaction,
				() -> ledger.creditPurchasedLives(new LivesPurchase(cohorte.id(), alumnoId, 5, referencia))))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
		LivesReceipt otraVez = en(escuela.id(), transaction,
				() -> ledger.creditPurchasedLives(new LivesPurchase(cohorte.id(), alumnoId, 1, referencia)));

		assertThat(otraVez.repeated()).isTrue();
		assertThat(otraVez.entryId()).isEqualTo(una.entryId());
		assertThat(TenantScope.call(escuela.id(), () -> accounts.find(cohorte.id(), alumnoId)).orElseThrow().lives())
				.isEqualTo(2);
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/** Criterio 19, y el evento que sí sale cuando la transacción se confirma. */
	@Test
	void un_cobro_deshecho_con_la_transaccion_de_quien_llama_no_deja_nada() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		ajuste(docente, cohorte.id(), "CREDIT", 100, "CLASS_PARTICIPATION", null, List.of(alumnoId))
				.expectStatus().isCreated();
		int antes = oyente.de(alumnoId).size();

		CoinReceipt deshecho = TenantScope.call(escuela.id(), () -> transaction.execute(tx -> {
			CoinReceipt recibo = ledger.charge(cobro(cohorte.id(), alumnoId, "30", UUID.randomUUID()));
			tx.setRollbackOnly();
			return recibo;
		}));

		assertThat(deshecho.balanceAfter()).isEqualByComparingTo("70");
		assertThat(saldo(escuela, cohorte.id(), alumnoId)).isEqualByComparingTo("100");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry WHERE id = ?", Integer.class,
				deshecho.entryId())).isZero();
		assertThat(oyente.de(alumnoId)).hasSize(antes);

		CoinReceipt confirmado = en(escuela.id(), transaction,
				() -> ledger.charge(cobro(cohorte.id(), alumnoId, "30", UUID.randomUUID())));
		assertThat(oyente.de(alumnoId)).hasSize(antes + 1).last().isInstanceOfSatisfying(CoinsMoved.class, evento -> {
			assertThat(evento.entryId()).isEqualTo(confirmado.entryId());
			assertThat(evento.type()).isEqualTo("PURCHASE_DEBIT");
			assertThat(evento.amount()).isEqualByComparingTo("-30");
			assertThat(evento.balanceAfter()).isEqualByComparingTo("70");
			assertThat(evento.organizationId()).isEqualTo(escuela.id());
			assertThat(evento.actorId()).as("una compra la hace el sistema").isNull();
		});
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/** El {@code spi} escribe solo dentro de la transacción de quien llama, y con organización en el hilo. */
	@Test
	void sin_transaccion_ni_organizacion_no_escribe() {
		TestOrganization escuela = organizations.create();
		Charge cobro = cobro(UUID.randomUUID(), UUID.randomUUID(), "1", UUID.randomUUID());

		assertThatThrownBy(() -> TenantScope.run(escuela.id(), () -> ledger.charge(cobro)))
				.isInstanceOf(IllegalTransactionStateException.class);
		assertThatThrownBy(() -> transaction.execute(tx -> ledger.charge(cobro))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> en(escuela.id(), transaction,
				() -> ledger.charge(new Charge(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("1.001"),
						ChargeKind.PURCHASE, UUID.randomUUID(), null))))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> en(escuela.id(), transaction,
				() -> ledger.charge(new Charge(UUID.randomUUID(), UUID.randomUUID(), BigDecimal.ONE, ChargeKind.PURCHASE,
						UUID.randomUUID(), "x".repeat(101)))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	static Charge cobro(UUID cohortId, UUID studentId, String monto, UUID referencia) {
		return new Charge(cohortId, studentId, new BigDecimal(monto), ChargeKind.PURCHASE, referencia, "Compra de prueba");
	}

	private BigDecimal saldo(TestOrganization organization, UUID cohortId, UUID studentId) {
		return TenantScope.call(organization.id(), () -> accounts.find(cohortId, studentId)).orElseThrow().balance();
	}

	/** Registra los eventos de {@code economy} que llegan después del commit, como los recibiría otro módulo. */
	public static final class Oyente {

		private final List<Object> received = new CopyOnWriteArrayList<>();

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT,
				classes = {CoinsMoved.class, LivesMoved.class, LivesExhausted.class})
		public void on(Object event) {
			received.add(event);
		}

		/** Los de ese alumno, en el orden en que llegaron. */
		public List<Object> de(UUID studentId) {
			return received.stream().filter(event -> studentId.equals(studentOf(event))).toList();
		}

		private static UUID studentOf(Object event) {
			return switch (event) {
				case CoinsMoved e -> e.studentId();
				case LivesMoved e -> e.studentId();
				case LivesExhausted e -> e.studentId();
				default -> null;
			};
		}
	}
}
