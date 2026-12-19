package com.aulaquest.economy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.economy.spi.AccountView;
import com.aulaquest.economy.spi.ChallengeSettlement;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.EconomyAccounts;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.LifeStake;
import com.aulaquest.economy.spi.SettlementReceipt;
import com.aulaquest.economy.spi.StakeReceipt;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.en;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La vida en juego de un intento de desafío, su liquidación, el premio y el aviso de vidas agotadas (criterios 25 a 31). */
@IntegrationTest
class VidasEnJuegoIT {

	private final TestOrganizations organizations;
	private final ChallengeStakes stakes;
	private final EconomyAccounts accounts;
	private final EconomyLedger ledger;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final EconomiaSpiIT.Oyente oyente;

	@Autowired
	VidasEnJuegoIT(TestOrganizations organizations, ChallengeStakes stakes, EconomyAccounts accounts,
			EconomyLedger ledger, JdbcTemplate jdbc, PlatformTransactionManager transactions, EconomiaSpiIT.Oyente oyente) {
		this.organizations = organizations;
		this.stakes = stakes;
		this.accounts = accounts;
		this.ledger = ledger;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.oyente = oyente;
	}

	/** Criterios 25 y 31. */
	@Test
	void con_una_vida_se_reserva_una_sola_vez_y_reservar_no_avisa_que_se_agotaron() {
		Curso curso = curso(1);
		UUID a = UUID.randomUUID();

		StakeReceipt reserva = reservar(curso, a);
		assertThat(reserva.lives()).isEqualTo(1);
		assertThat(reserva.reservedLives()).isEqualTo(1);
		assertThat(reserva.repeated()).isFalse();
		assertThatThrownBy(() -> reservar(curso, UUID.randomUUID())).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.NO_LIVES_LEFT));
		StakeReceipt otraVez = reservar(curso, a);
		assertThat(otraVez.holdId()).isEqualTo(reserva.holdId());
		assertThat(otraVez.repeated()).isTrue();

		AccountView cuenta = cuenta(curso);
		assertThat(cuenta.lives()).isEqualTo(1);
		assertThat(cuenta.reservedLives()).isEqualTo(1);
		assertThat(agotadas(curso)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Dos reservas a la vez para intentos distintos sobre una cuenta con 1 vida: pasa una. */
	@Test
	void dos_reservas_a_la_vez_con_una_vida_pasa_una() throws Exception {
		Curso curso = curso(1);
		CountDownLatch primeraReservo = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		List<Object> resultados = new ArrayList<>();
		try {
			Future<Object> primera = hilos.submit(() -> intento(() -> en(curso.escuela().id(), transaction, () -> {
				StakeReceipt recibo = stakes.stakeLife(new LifeStake(curso.cohorte().id(), curso.alumno(), UUID.randomUUID()));
				primeraReservo.countDown();
				dormir(500);
				return recibo;
			})));
			assertThat(primeraReservo.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Object> segunda = hilos.submit(() -> intento(() -> reservar(curso, UUID.randomUUID())));
			resultados.add(primera.get(20, TimeUnit.SECONDS));
			resultados.add(segunda.get(20, TimeUnit.SECONDS));
		} finally {
			hilos.shutdownNow();
		}

		assertThat(resultados).filteredOn(StakeReceipt.class::isInstance).hasSize(1);
		assertThat(resultados).filteredOn(ProblemException.class::isInstance).singleElement()
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.NO_LIVES_LEFT));
		assertThat(cuenta(curso).reservedLives()).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 26: desaprobado pierde la vida en juego, una sola vez, y avisa que se agotaron. */
	@Test
	void desaprobado_pierde_la_vida_una_vez_y_avisa_que_se_agotaron() {
		Curso curso = curso(1);
		UUID a = UUID.randomUUID();
		reservar(curso, a);

		SettlementReceipt liquidado = liquidar(curso, a, false, null);
		SettlementReceipt otraVez = liquidar(curso, a, false, null);

		assertThat(liquidado.lifeLost()).isTrue();
		assertThat(liquidado.livesAfter()).isZero();
		assertThat(otraVez.repeated()).isTrue();
		assertThat(otraVez.lifeEntryId()).isEqualTo(liquidado.lifeEntryId());
		assertThat(jdbc.queryForList("SELECT type || ' ' || quantity || ' ' || reference_id FROM economy_life_entry"
				+ " WHERE id = ?", String.class, liquidado.lifeEntryId())).containsExactly("CHALLENGE_DEBIT -1 " + a);
		assertThat(contar("SELECT COUNT(*) FROM economy_life_entry e JOIN economy_account c ON c.id = e.account_id"
				+ " WHERE c.cohort_id = ? AND e.type = 'CHALLENGE_DEBIT'", curso)).isEqualTo(1);
		assertThat(oyente.de(curso.alumno())).filteredOn(LivesMoved.class::isInstance)
				.extracting(e -> ((LivesMoved) e).type()).containsExactly("INITIAL_CREDIT", "CHALLENGE_DEBIT");
		assertThat(agotadas(curso)).singleElement().satisfies(e -> {
			assertThat(e.entryId()).isEqualTo(liquidado.lifeEntryId());
			assertThat(e.cohortId()).isEqualTo(curso.cohorte().id());
			assertThat(e.organizationId()).isEqualTo(curso.escuela().id());
		});
		AccountView cuenta = cuenta(curso);
		assertThat(cuenta.lives()).isZero();
		assertThat(cuenta.reservedLives()).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 27: aprobado cobra su premio y no pierde la vida; con premio 0 no hay asiento de monedas. */
	@Test
	void aprobado_cobra_el_premio_y_la_reserva_se_libera() {
		Curso curso = curso(3);
		UUID a = UUID.randomUUID();
		reservar(curso, a);

		SettlementReceipt aprobado = liquidar(curso, a, true, "50");
		assertThat(aprobado.lifeLost()).isFalse();
		assertThat(aprobado.livesAfter()).isEqualTo(3);
		assertThat(aprobado.balanceAfter()).isEqualByComparingTo("50");
		assertThat(jdbc.queryForList("SELECT type || ' ' || amount || ' ' || reference_id FROM economy_coin_entry"
				+ " WHERE id = ?", String.class, aprobado.coinEntryId())).containsExactly("CHALLENGE_CREDIT 50.00 " + a);
		assertThat(jdbc.queryForObject("SELECT status || ' ' || release_reason FROM economy_life_hold WHERE attempt_id = ?",
				String.class, a)).isEqualTo("RELEASED PASSED");
		assertThat(liquidar(curso, a, true, "50").repeated()).isTrue();

		UUID c = UUID.randomUUID();
		reservar(curso, c);
		SettlementReceipt sinPremio = liquidar(curso, c, true, "0");
		assertThat(sinPremio.coinEntryId()).isNull();
		assertThat(contar("SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account c ON c.id = e.account_id"
				+ " WHERE c.cohort_id = ?", curso)).isEqualTo(1);
		assertThat(contar("SELECT COUNT(*) FROM economy_life_entry e JOIN economy_account c ON c.id = e.account_id"
				+ " WHERE c.cohort_id = ?", curso)).isEqualTo(1);
		assertThat(cuenta(curso).lives()).isEqualTo(3);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 28: el premio se corta en el saldo máximo. */
	@Test
	void el_premio_se_corta_en_el_saldo_maximo() {
		Curso curso = curso(3);
		Economia.llenar(jdbc, curso.cohorte().id(), curso.alumno(), "9999999999.00");

		SettlementReceipt aprobado = liquidar(curso, UUID.randomUUID(), true, "50");

		assertThat(jdbc.queryForObject("SELECT amount FROM economy_coin_entry WHERE id = ?", BigDecimal.class,
				aprobado.coinEntryId())).isEqualByComparingTo("0.99");
		assertThat(cuenta(curso).balance()).isEqualByComparingTo("9999999999.99");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 29: cancelar el intento o retirar al alumno libera la reserva sin asiento. */
	@Test
	void cancelar_o_retirar_libera_la_reserva_sin_asiento() {
		Curso curso = curso(2);
		UUID a = UUID.randomUUID();
		reservar(curso, a);

		assertThat(liberar(curso, a)).isTrue();
		assertThat(liberar(curso, a)).isFalse();
		assertThat(jdbc.queryForObject("SELECT status || ' ' || release_reason FROM economy_life_hold WHERE attempt_id = ?",
				String.class, a)).isEqualTo("RELEASED CANCELLED");
		assertThat(cuenta(curso).reservedLives()).isZero();

		UUID b = UUID.randomUUID();
		reservar(curso, b);
		Economia.retirar(curso.docente(), curso.inscripcion());

		assertThat(jdbc.queryForObject("SELECT status || ' ' || release_reason FROM economy_life_hold WHERE attempt_id = ?",
				String.class, b)).isEqualTo("RELEASED ACCOUNT_CLOSED");
		assertThat(liberar(curso, b)).isFalse();
		AccountView cuenta = cuenta(curso);
		assertThat(cuenta.lives()).isEqualTo(2);
		assertThat(cuenta.reservedLives()).isZero();
		assertThat(cuenta.open()).isFalse();
		assertThat(contar("SELECT COUNT(*) FROM economy_life_entry e JOIN economy_account c ON c.id = e.account_id"
				+ " WHERE c.cohort_id = ?", curso)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 30: una liquidación deshecha no deja asiento, la reserva sigue y no hay aviso. */
	@Test
	void una_liquidacion_deshecha_no_deja_nada() {
		Curso curso = curso(1);
		UUID a = UUID.randomUUID();
		reservar(curso, a);

		SettlementReceipt deshecha = TenantScope.call(curso.escuela().id(), () -> transaction.execute(tx -> {
			SettlementReceipt recibo = stakes.settle(new ChallengeSettlement(curso.cohorte().id(), curso.alumno(), a,
					false, null, null));
			tx.setRollbackOnly();
			return recibo;
		}));

		assertThat(deshecha.lifeLost()).isTrue();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_life_entry WHERE id = ?", Integer.class,
				deshecha.lifeEntryId())).isZero();
		assertThat(jdbc.queryForObject("SELECT status FROM economy_life_hold WHERE attempt_id = ?", String.class, a))
				.isEqualTo("PENDING");
		AccountView cuenta = cuenta(curso);
		assertThat(cuenta.lives()).isEqualTo(1);
		assertThat(cuenta.reservedLives()).isEqualTo(1);
		assertThat(agotadas(curso)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Criterio 26 sin vida en juego: un intento desaprobado que no tenía reserva se liquida igual, una
	 * vez; liquidarlo después como aprobado con premio devuelve lo mismo y no paga.
	 */
	@Test
	void desaprobado_sin_vida_en_juego_se_liquida_una_sola_vez() {
		Curso curso = curso(2);
		UUID a = UUID.randomUUID();

		SettlementReceipt desaprobado = liquidar(curso, a, false, null);
		SettlementReceipt despues = liquidar(curso, a, true, "50");

		assertThat(desaprobado.repeated()).isFalse();
		assertThat(desaprobado.lifeLost()).isFalse();
		assertThat(despues.repeated()).isTrue();
		assertThat(despues.coinEntryId()).isNull();
		assertThat(despues.balanceAfter()).isEqualByComparingTo("0");
		assertThat(sinMovimientos(curso)).isTrue();
		assertThat(cuenta(curso).lives()).isEqualTo(2);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 27 sin vida en juego: aprobado sin premio deja constancia, y el premio que llega después no se paga. */
	@Test
	void aprobado_sin_premio_se_liquida_una_sola_vez() {
		Curso curso = curso(2);
		UUID a = UUID.randomUUID();

		SettlementReceipt sinPremio = liquidar(curso, a, true, "0");
		SettlementReceipt conPremio = liquidar(curso, a, true, "30");

		assertThat(sinPremio.repeated()).isFalse();
		assertThat(sinPremio.coinEntryId()).isNull();
		assertThat(conPremio.repeated()).isTrue();
		assertThat(conPremio.coinEntryId()).isNull();
		assertThat(sinMovimientos(curso)).isTrue();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Criterio 28 con el saldo ya en el máximo: el premio entero se corta y no deja asiento; si el alumno
	 * gasta y el intento se liquida otra vez, no cobra lo que antes no entró.
	 */
	@Test
	void un_premio_cortado_en_el_maximo_se_liquida_una_sola_vez() {
		Curso curso = curso(2);
		Economia.llenar(jdbc, curso.cohorte().id(), curso.alumno(), "9999999999.99");
		UUID a = UUID.randomUUID();

		SettlementReceipt cortado = liquidar(curso, a, true, "50");
		en(curso.escuela().id(), transaction, () -> ledger.charge(EconomiaSpiIT.cobro(curso.cohorte().id(), curso.alumno(),
				"100", UUID.randomUUID())));
		SettlementReceipt otraVez = liquidar(curso, a, true, "50");

		assertThat(cortado.repeated()).isFalse();
		assertThat(cortado.coinEntryId()).isNull();
		assertThat(otraVez.repeated()).isTrue();
		assertThat(otraVez.coinEntryId()).isNull();
		assertThat(cuenta(curso).balance()).isEqualByComparingTo("9999999899.99");
		assertThat(contar("SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account c ON c.id = e.account_id"
				+ " WHERE c.cohort_id = ? AND e.type = 'CHALLENGE_CREDIT'", curso)).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Decisión 105: archivar la cohorte cierra la cuenta y libera sus vidas en juego, sin asiento. */
	@Test
	void archivar_la_cohorte_libera_las_vidas_en_juego() {
		Curso curso = curso(2);
		UUID a = UUID.randomUUID();
		reservar(curso, a);

		Economia.archivar(curso.docente(), curso.cohorte(), curso.inscripcion());

		assertThat(jdbc.queryForObject("SELECT status || ' ' || release_reason FROM economy_life_hold WHERE attempt_id = ?",
				String.class, a)).isEqualTo("RELEASED ACCOUNT_CLOSED");
		AccountView cuenta = cuenta(curso);
		assertThat(cuenta.open()).isFalse();
		assertThat(cuenta.lives()).isEqualTo(2);
		assertThat(cuenta.reservedLives()).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Ni monedas ni vidas fuera de las iniciales. */
	private boolean sinMovimientos(Curso curso) {
		return contar("SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account c ON c.id = e.account_id"
				+ " WHERE c.cohort_id = ?", curso) == 0
				&& contar("SELECT COUNT(*) FROM economy_life_entry e JOIN economy_account c ON c.id = e.account_id"
						+ " WHERE c.cohort_id = ? AND e.type <> 'INITIAL_CREDIT'", curso) == 0;
	}

	/** Un alumno validado en una organización con {@code PAR-12} en esas vidas iniciales (y hasta 10). */
	private Curso curso(int vidas) {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, vidas, 10);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		UUID inscripcion = Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		return new Curso(escuela, docente, cohorte, escuela.user(Role.STUDENT).id(), inscripcion);
	}

	private record Curso(TestOrganization escuela, RestTestClient docente, Economia.Cohorte cohorte, UUID alumno,
			UUID inscripcion) {
	}

	private StakeReceipt reservar(Curso curso, UUID intento) {
		return en(curso.escuela().id(), transaction,
				() -> stakes.stakeLife(new LifeStake(curso.cohorte().id(), curso.alumno(), intento)));
	}

	private SettlementReceipt liquidar(Curso curso, UUID intento, boolean aprobado, String premio) {
		return en(curso.escuela().id(), transaction, () -> stakes.settle(new ChallengeSettlement(curso.cohorte().id(),
				curso.alumno(), intento, aprobado, premio == null ? null : new BigDecimal(premio), "Desafío de prueba")));
	}

	private boolean liberar(Curso curso, UUID intento) {
		return en(curso.escuela().id(), transaction,
				() -> stakes.releaseLife(curso.cohorte().id(), curso.alumno(), intento)).released();
	}

	private AccountView cuenta(Curso curso) {
		return TenantScope.call(curso.escuela().id(), () -> accounts.find(curso.cohorte().id(), curso.alumno()))
				.orElseThrow();
	}

	private List<LivesExhausted> agotadas(Curso curso) {
		return oyente.de(curso.alumno()).stream().filter(LivesExhausted.class::isInstance).map(LivesExhausted.class::cast)
				.toList();
	}

	private int contar(String sql, Curso curso) {
		return jdbc.queryForObject(sql, Integer.class, curso.cohorte().id());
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
