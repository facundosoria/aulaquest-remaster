package com.aulaquest.economy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import com.aulaquest.economy.spi.AccountView;
import com.aulaquest.economy.spi.ChallengeSettlement;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.EconomyAccounts;
import com.aulaquest.economy.spi.LifeRecovery;
import com.aulaquest.economy.spi.LifeStake;
import com.aulaquest.economy.spi.RecoveryReceipt;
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
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.en;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@code ChallengeStakes.recoverLife}: la vida que devuelve aprobar un intento de recuperación ({@code roadmap/T6}). */
@IntegrationTest
class RecuperarVidaIT {

	private final TestOrganizations organizations;
	private final ChallengeStakes stakes;
	private final EconomyAccounts accounts;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final EconomiaSpiIT.Oyente oyente;

	@Autowired
	RecuperarVidaIT(TestOrganizations organizations, ChallengeStakes stakes, EconomyAccounts accounts, JdbcTemplate jdbc,
			PlatformTransactionManager transactions, EconomiaSpiIT.Oyente oyente) {
		this.organizations = organizations;
		this.stakes = stakes;
		this.accounts = accounts;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.oyente = oyente;
	}

	@Test
	void suma_una_vida_con_el_intento_de_referencia_y_otra_vez_es_repetido() {
		Curso curso = curso(1, 3);
		UUID intento = UUID.randomUUID();

		RecoveryReceipt recibo = recuperar(curso, intento);
		RecoveryReceipt otraVez = recuperar(curso, intento);

		assertThat(recibo.recovered()).isTrue();
		assertThat(recibo.repeated()).isFalse();
		assertThat(recibo.livesAfter()).isEqualTo(2);
		assertThat(otraVez).isEqualTo(new RecoveryReceipt(recibo.lifeEntryId(), 2, true, true));
		assertThat(cuenta(curso).lives()).isEqualTo(2);
		assertThat(asientos(curso)).containsExactly(Map.of("id", recibo.lifeEntryId(), "type", "RECOVERY_CREDIT",
				"quantity", 1, "lives_after", 2, "reference_id", intento));
		assertThat(oyente.de(curso.alumno())).filteredOn(LivesMoved.class::isInstance).map(LivesMoved.class::cast)
				.extracting(LivesMoved::type, LivesMoved::quantity, LivesMoved::livesAfter)
				.contains(org.assertj.core.groups.Tuple.tuple("RECOVERY_CREDIT", 1, 2));

		// Otro intento aprobado suma otra.
		assertThat(recuperar(curso, UUID.randomUUID()).livesAfter()).isEqualTo(3);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void en_el_maximo_no_suma_y_no_es_un_error() {
		Curso curso = curso(3, 3);

		RecoveryReceipt recibo = recuperar(curso, UUID.randomUUID());

		assertThat(recibo).isEqualTo(new RecoveryReceipt(null, 3, false, false));
		assertThat(cuenta(curso).lives()).isEqualTo(3);
		assertThat(asientos(curso)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * En el máximo queda constancia del intento aunque no se mueva nada (hallazgo 4 de la revisión,
	 * {@code idempotencia-con-huecos}): si el alumno pierde una vida y llega otra vez el mismo intento, es repetido y no
	 * suma.
	 */
	@Test
	void en_el_maximo_deja_constancia_y_el_mismo_intento_despues_de_perder_una_vida_no_suma() {
		Curso curso = curso(3, 3);
		UUID intento = UUID.randomUUID();

		assertThat(recuperar(curso, intento)).isEqualTo(new RecoveryReceipt(null, 3, false, false));
		perderUnaVida(curso);
		assertThat(cuenta(curso).lives()).isEqualTo(2);

		assertThat(recuperar(curso, intento)).isEqualTo(new RecoveryReceipt(null, 3, false, true));
		assertThat(cuenta(curso).lives()).isEqualTo(2);
		assertThat(asientos(curso)).isEmpty();
		assertThat(constancias(curso.cohorte().id())).containsExactly(Map.of("attempt_id", intento, "lives_after", 3));
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * El mismo intento en otra cuenta (otro alumno u otra cohorte: acá, el mismo alumno en otra cohorte) es 409 y no
	 * escribe nada en la otra cuenta; la primera no cambia.
	 */
	@Test
	void el_mismo_intento_en_otra_cuenta_es_409_y_no_escribe() {
		Curso curso = curso(1, 3);
		Economia.Cohorte otra = Economia.cohorteActiva(curso.docente());
		Economia.validado(curso.docente(), curso.escuela().as(Role.STUDENT), otra, "2");
		UUID intento = UUID.randomUUID();
		RecoveryReceipt recibo = recuperar(curso, intento);

		assertThatThrownBy(() -> en(curso.escuela().id(), transaction,
				() -> stakes.recoverLife(new LifeRecovery(otra.id(), curso.alumno(), intento))))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));

		assertThat(TenantScope.call(curso.escuela().id(), () -> accounts.find(otra.id(), curso.alumno())).orElseThrow()
				.lives()).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM economy_life_entry e JOIN economy_account c"
				+ " ON c.id = e.account_id WHERE c.cohort_id = ? AND e.type = 'RECOVERY_CREDIT'", Integer.class, otra.id()))
				.isZero();
		assertThat(constancias(otra.id())).isEmpty();
		assertThat(recuperar(curso, intento)).isEqualTo(new RecoveryReceipt(recibo.lifeEntryId(), 2, true, true));
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
		EconomyInvariants.assertHold(jdbc, otra.id());
	}

	/**
	 * Dos veces el mismo intento a la vez con el alumno en el máximo: el primero deja la constancia con la cuenta
	 * bloqueada y no confirma hasta que el segundo espera ese bloqueo. El segundo la ve: repetido, una sola constancia.
	 */
	@Test
	void en_el_maximo_dos_veces_el_mismo_intento_a_la_vez_dejan_una_constancia() throws Exception {
		Curso curso = curso(3, 3);
		UUID intento = UUID.randomUUID();
		CountDownLatch recupero = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);

		CompletableFuture<RecoveryReceipt> primero = CompletableFuture.supplyAsync(() -> en(curso.escuela().id(),
				transaction, () -> {
					RecoveryReceipt recibo = stakes.recoverLife(new LifeRecovery(curso.cohorte().id(), curso.alumno(), intento));
					recupero.countDown();
					esperar(soltar);
					return recibo;
				}));
		assertThat(recupero.await(10, TimeUnit.SECONDS)).isTrue();
		CompletableFuture<RecoveryReceipt> segundo = CompletableFuture.supplyAsync(() -> recuperar(curso, intento));
		esperarHasta(() -> jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock'", Integer.class) > 0);
		soltar.countDown();

		assertThat(primero.get(10, TimeUnit.SECONDS)).isEqualTo(new RecoveryReceipt(null, 3, false, false));
		assertThat(segundo.get(10, TimeUnit.SECONDS)).isEqualTo(new RecoveryReceipt(null, 3, false, true));
		assertThat(constancias(curso.cohorte().id())).hasSize(1);
		assertThat(asientos(curso)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Dos veces el mismo intento a la vez: el primero bloquea la cuenta y no confirma hasta que el segundo está
	 * esperando ese bloqueo (lo dice {@code pg_stat_activity}). El segundo ve el asiento del primero: uno solo.
	 */
	@Test
	void dos_veces_el_mismo_intento_a_la_vez_dejan_un_asiento() throws Exception {
		Curso curso = curso(1, 5);
		UUID intento = UUID.randomUUID();
		CountDownLatch recupero = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);

		CompletableFuture<RecoveryReceipt> primero = CompletableFuture.supplyAsync(() -> en(curso.escuela().id(),
				transaction, () -> {
					RecoveryReceipt recibo = stakes.recoverLife(new LifeRecovery(curso.cohorte().id(), curso.alumno(), intento));
					recupero.countDown();
					esperar(soltar);
					return recibo;
				}));
		assertThat(recupero.await(10, TimeUnit.SECONDS)).isTrue();
		CompletableFuture<RecoveryReceipt> segundo = CompletableFuture.supplyAsync(() -> recuperar(curso, intento));
		esperarHasta(() -> jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock'", Integer.class) > 0);
		soltar.countDown();

		RecoveryReceipt uno = primero.get(10, TimeUnit.SECONDS);
		RecoveryReceipt dos = segundo.get(10, TimeUnit.SECONDS);
		assertThat(uno.repeated()).isFalse();
		assertThat(dos).isEqualTo(new RecoveryReceipt(uno.lifeEntryId(), 2, true, true));
		assertThat(asientos(curso)).hasSize(1);
		assertThat(cuenta(curso).lives()).isEqualTo(2);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void con_la_cuenta_cerrada_es_account_closed_y_sin_transaccion_no_corre() {
		Curso curso = curso(1, 3);
		Economia.retirar(curso.docente(), curso.inscripcion());

		assertThatThrownBy(() -> recuperar(curso, UUID.randomUUID())).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.ACCOUNT_CLOSED));
		assertThatThrownBy(() -> TenantScope.run(curso.escuela().id(),
				() -> stakes.recoverLife(new LifeRecovery(curso.cohorte().id(), curso.alumno(), UUID.randomUUID()))))
				.isInstanceOf(IllegalTransactionStateException.class);
		assertThat(asientos(curso)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	private Curso curso(int iniciales, int maximo) {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, iniciales, maximo);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		UUID inscripcion = Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		return new Curso(escuela, docente, cohorte, escuela.user(Role.STUDENT).id(), inscripcion);
	}

	private record Curso(TestOrganization escuela, RestTestClient docente, Economia.Cohorte cohorte, UUID alumno,
			UUID inscripcion) {
	}

	private RecoveryReceipt recuperar(Curso curso, UUID intento) {
		return en(curso.escuela().id(), transaction,
				() -> stakes.recoverLife(new LifeRecovery(curso.cohorte().id(), curso.alumno(), intento)));
	}

	/** Pone una vida en juego en otro intento y lo desaprueba: el alumno pierde una vida. */
	private void perderUnaVida(Curso curso) {
		UUID otro = UUID.randomUUID();
		en(curso.escuela().id(), transaction, () -> {
			stakes.stakeLife(new LifeStake(curso.cohorte().id(), curso.alumno(), otro));
			return stakes.settle(new ChallengeSettlement(curso.cohorte().id(), curso.alumno(), otro, false, null, null));
		});
	}

	/** Las constancias de recuperación de la cohorte: una por intento, haya movido o no una vida. */
	private List<Map<String, Object>> constancias(UUID cohortId) {
		return jdbc.queryForList("SELECT r.attempt_id, r.lives_after FROM economy_life_recovery r"
				+ " JOIN economy_account c ON c.id = r.account_id WHERE c.cohort_id = ? ORDER BY r.created_at", cohortId);
	}

	private AccountView cuenta(Curso curso) {
		return TenantScope.call(curso.escuela().id(), () -> accounts.find(curso.cohorte().id(), curso.alumno()))
				.orElseThrow();
	}

	/** Los asientos de recuperación de la cuenta del alumno, del más viejo al más nuevo. */
	private List<Map<String, Object>> asientos(Curso curso) {
		return jdbc.queryForList("SELECT e.id, e.type, e.quantity, e.lives_after, e.reference_id FROM economy_life_entry e"
				+ " JOIN economy_account c ON c.id = e.account_id WHERE c.cohort_id = ? AND e.type = 'RECOVERY_CREDIT'"
				+ " ORDER BY e.created_at, e.id", curso.cohorte().id());
	}

	private static void esperar(CountDownLatch latch) {
		try {
			if (!latch.await(10, TimeUnit.SECONDS)) {
				throw new AssertionError("Nadie soltó la primera recuperación");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	private static void esperarHasta(BooleanSupplier condicion) throws InterruptedException {
		Instant limite = Instant.now().plus(Duration.ofSeconds(10));
		while (!condicion.getAsBoolean()) {
			if (Instant.now().isAfter(limite)) {
				throw new AssertionError("La segunda recuperación no llegó a esperar el bloqueo de la cuenta");
			}
			Thread.sleep(20);
		}
	}
}
