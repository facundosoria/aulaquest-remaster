package com.aulaquest.economy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.economy.application.AccountSweep;
import com.aulaquest.economy.spi.AdjustmentReceipt;
import com.aulaquest.economy.spi.ChallengeSettlement;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.LifeOutcome;
import com.aulaquest.economy.spi.LifeRecovery;
import com.aulaquest.economy.spi.LifeStake;
import com.aulaquest.economy.spi.SettlementAdjustment;
import com.aulaquest.economy.spi.SettlementReceipt;
import com.aulaquest.economy.spi.event.LivesExhausted;
import com.aulaquest.economy.spi.event.LivesMoved;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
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

/**
 * La vida al corregir la nota de un intento o anularlo ({@code docs/specs/challenges-notas/spec.md}, criterios 10,
 * 15, 30 y 32, en lo de {@code economy}), y la liquidación que no la cobra ({@code keepLife}).
 */
@IntegrationTest
class AjusteDeVidasIT {

	private final TestOrganizations organizations;
	private final ChallengeStakes stakes;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final EconomiaSpiIT.Oyente oyente;
	private final AccountSweep sweep;

	@Autowired
	AjusteDeVidasIT(TestOrganizations organizations, ChallengeStakes stakes, JdbcTemplate jdbc,
			PlatformTransactionManager transactions, EconomiaSpiIT.Oyente oyente, AccountSweep sweep) {
		this.organizations = organizations;
		this.stakes = stakes;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.oyente = oyente;
		this.sweep = sweep;
	}

	@Test
	void el_que_la_habia_perdido_la_recupera_al_aprobar() {
		Curso curso = curso(2, 10);
		UUID a = jugado(curso, false);

		assertThat(vida(curso, a, true, LifeOutcome.NOT_LOST)).isEqualTo(1);

		assertThat(vidas(curso)).isEqualTo("2 0");
		assertThat(asientos(curso)).containsExactly("CHALLENGE_DEBIT -1", "CHALLENGE_ADJUST_CREDIT 1");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void con_las_vidas_en_el_maximo_no_la_recupera_y_no_es_error() {
		Curso curso = curso(2, 10);
		UUID a = jugado(curso, false);
		Economia.vidas(curso.escuela(), 0, 1);

		AdjustmentReceipt recibo = ajustar(curso, pedido(curso, a, true, "0", LifeOutcome.NOT_LOST));

		assertThat(recibo.livesMoved()).isZero();
		assertThat(recibo.repeated()).isFalse();
		assertThat(vidas(curso)).isEqualTo("1 0");
		assertThat(constancias(curso)).isEqualTo(1);
		// Con lugar, otra revisión sí la devuelve.
		Economia.vidas(curso.escuela(), 0, 2);
		assertThat(vida(curso, a, true, LifeOutcome.NOT_LOST)).isEqualTo(1);
		assertThat(vidas(curso)).isEqualTo("2 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void el_aprobado_con_vida_en_juego_la_pierde_al_desaprobar_y_en_el_mismo_ajuste_las_monedas() {
		Curso curso = curso(2, 10);
		UUID a = UUID.randomUUID();
		reservar(curso, a);
		liquidar(curso, a, true, "100", false);

		AdjustmentReceipt recibo = ajustar(curso, pedido(curso, a, false, "0", LifeOutcome.LOST));

		assertThat(recibo.coinsMoved()).isEqualByComparingTo("-100");
		assertThat(recibo.livesMoved()).isEqualTo(-1);
		assertThat(vidas(curso)).isEqualTo("1 0");
		assertThat(asientos(curso)).containsExactly("CHALLENGE_ADJUST_DEBIT -1");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void sin_una_vida_libre_no_saca_la_que_esta_en_juego() {
		Curso curso = curso(1, 10);
		UUID a = jugado(curso, true);
		reservar(curso, UUID.randomUUID());

		assertThat(vida(curso, a, false, LifeOutcome.LOST)).isZero();

		assertThat(vidas(curso)).isEqualTo("1 1");
		assertThat(constancias(curso)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void ir_y_volver_nunca_suma_ni_resta_mas_de_una() {
		Curso curso = curso(5, 10);
		UUID aprobado = jugado(curso, true);
		UUID desaprobado = jugado(curso, false);
		assertThat(vidas(curso)).isEqualTo("4 0");

		assertThat(List.of(vida(curso, aprobado, false, LifeOutcome.LOST), vida(curso, aprobado, false, LifeOutcome.LOST),
				vida(curso, aprobado, true, LifeOutcome.NOT_LOST), vida(curso, aprobado, true, LifeOutcome.NOT_LOST),
				vida(curso, aprobado, false, LifeOutcome.LOST))).containsExactly(-1, 0, 1, 0, -1);
		assertThat(vidas(curso)).isEqualTo("3 0");
		assertThat(List.of(vida(curso, desaprobado, false, LifeOutcome.LOST),
				vida(curso, desaprobado, true, LifeOutcome.NOT_LOST), vida(curso, desaprobado, true, LifeOutcome.NOT_LOST),
				vida(curso, desaprobado, false, LifeOutcome.LOST), vida(curso, desaprobado, false, LifeOutcome.LOST)))
				.containsExactly(0, 1, 0, -1, 0);
		assertThat(vidas(curso)).isEqualTo("3 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 15: anular (desaprobado) uno que la había perdido se la devuelve. */
	@Test
	void anular_el_que_la_habia_perdido_la_devuelve() {
		Curso curso = curso(2, 10);
		UUID a = jugado(curso, false);

		assertThat(vida(curso, a, false, LifeOutcome.NOT_LOST)).isEqualTo(1);

		assertThat(vidas(curso)).isEqualTo("2 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void la_que_libero_un_retiro_no_se_saca() {
		Curso curso = curso(2, 10);
		UUID a = UUID.randomUUID();
		reservar(curso, a);
		Economia.retirar(curso.docente(), curso.inscripcion());
		Economia.post(curso.docente(), Economia.COURSES + "/enrollments/{id}/reactivate", Map.of(), curso.inscripcion())
				.expectStatus().isOk();
		liquidar(curso, a, false, "0", false);

		assertThat(vida(curso, a, false, LifeOutcome.LOST)).isZero();
		assertThat(vida(curso, a, true, LifeOutcome.NOT_LOST)).isZero();

		assertThat(vidas(curso)).isEqualTo("2 0");
		assertThat(asientos(curso)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Cancelada, sin vida en juego o todavía sin liquidar: corregir no la mueve. */
	@Test
	void sin_una_vida_jugada_no_se_mueve_nada() {
		Curso curso = curso(2, 10);
		UUID cancelado = UUID.randomUUID();
		reservar(curso, cancelado);
		en(curso.escuela().id(), transaction,
				() -> stakes.releaseLife(curso.cohorte().id(), curso.alumno(), cancelado));
		UUID sinReserva = UUID.randomUUID();
		liquidar(curso, sinReserva, false, "0", false);
		UUID abierto = UUID.randomUUID();
		reservar(curso, abierto);

		for (UUID intento : List.of(cancelado, sinReserva, abierto)) {
			assertThat(vida(curso, intento, false, LifeOutcome.LOST)).isZero();
			assertThat(vida(curso, intento, true, LifeOutcome.NOT_LOST)).isZero();
		}

		assertThat(vidas(curso)).isEqualTo("2 1");
		assertThat(asientos(curso)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void el_de_recuperacion_pierde_la_que_dio_y_la_vuelve_a_dar() {
		Curso curso = curso(2, 10);
		UUID a = recuperado(curso);
		assertThat(vidas(curso)).isEqualTo("3 0");

		assertThat(List.of(vida(curso, a, false, LifeOutcome.NOT_RECOVERED),
				vida(curso, a, false, LifeOutcome.NOT_RECOVERED), vida(curso, a, true, LifeOutcome.RECOVERED),
				vida(curso, a, true, LifeOutcome.RECOVERED))).containsExactly(-1, 0, 1, 0);

		assertThat(vidas(curso)).isEqualTo("3 0");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account c"
				+ " ON c.id = e.account_id WHERE c.cohort_id = ?", Integer.class, curso.cohorte().id())).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El que se desaprobó al cerrar no había dado ninguna: al aprobar la da, hasta el máximo. */
	@Test
	void el_de_recuperacion_que_no_habia_dado_la_da_al_aprobar_hasta_el_maximo() {
		Curso curso = curso(2, 2);
		UUID a = UUID.randomUUID();

		assertThat(vida(curso, a, false, LifeOutcome.NOT_RECOVERED)).isZero();
		assertThat(vida(curso, a, true, LifeOutcome.RECOVERED)).isZero();
		Economia.vidas(curso.escuela(), 0, 3);
		assertThat(vida(curso, a, true, LifeOutcome.RECOVERED)).isEqualTo(1);

		assertThat(vidas(curso)).isEqualTo("3 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** En el máximo al cerrar no sumó: no hay nada que sacarle después. */
	@Test
	void el_de_recuperacion_que_no_sumo_en_el_maximo_no_pierde_ninguna() {
		Curso curso = curso(2, 2);
		UUID a = recuperado(curso);

		assertThat(vida(curso, a, false, LifeOutcome.NOT_RECOVERED)).isZero();

		assertThat(vidas(curso)).isEqualTo("2 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void el_de_recuperacion_no_saca_una_vida_en_juego() {
		Curso curso = curso(0, 10);
		UUID a = recuperado(curso);
		reservar(curso, UUID.randomUUID());

		assertThat(vida(curso, a, false, LifeOutcome.NOT_RECOVERED)).isZero();

		assertThat(vidas(curso)).isEqualTo("1 1");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 32: con el desafío ya aprobado, desaprobar no cuesta la vida, y corregir después no la mueve. */
	@Test
	void con_keep_life_la_reserva_se_libera_sin_perderla() {
		Curso curso = curso(2, 10);
		UUID a = UUID.randomUUID();
		reservar(curso, a);

		SettlementReceipt recibo = liquidar(curso, a, false, "0", true);

		assertThat(recibo.lifeLost()).isFalse();
		assertThat(recibo.lifeEntryId()).isNull();
		assertThat(recibo.livesAfter()).isEqualTo(2);
		assertThat(jdbc.queryForObject("SELECT status || ' ' || release_reason FROM economy_life_hold WHERE attempt_id = ?",
				String.class, a)).isEqualTo("RELEASED ALREADY_PASSED");
		// Otra vez, aunque ya no lo pida: la liquidación es una sola.
		assertThat(liquidar(curso, a, false, "0", false).repeated()).isTrue();
		assertThat(vida(curso, a, false, LifeOutcome.LOST)).isZero();
		assertThat(vida(curso, a, true, LifeOutcome.NOT_LOST)).isZero();
		assertThat(vidas(curso)).isEqualTo("2 0");
		assertThat(asientos(curso)).isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void con_keep_life_el_aprobado_cobra_y_queda_como_aprobado() {
		Curso curso = curso(2, 10);
		UUID a = UUID.randomUUID();
		reservar(curso, a);

		assertThat(liquidar(curso, a, true, "10", true).coinEntryId()).isNotNull();

		assertThat(vida(curso, a, false, LifeOutcome.LOST)).isEqualTo(-1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void la_misma_revision_no_mueve_de_nuevo_y_con_otra_vida_es_409() {
		Curso curso = curso(3, 10);
		UUID a = jugado(curso, true);
		SettlementAdjustment pedido = pedido(curso, a, false, "0", LifeOutcome.LOST);
		ajustar(curso, pedido);

		AdjustmentReceipt otraVez = ajustar(curso, pedido);

		assertThat(otraVez.repeated()).isTrue();
		assertThat(otraVez.livesMoved()).isEqualTo(-1);
		assertThatThrownBy(() -> ajustar(curso, new SettlementAdjustment(pedido.revisionId(), a, curso.cohorte().id(),
				curso.alumno(), false, BigDecimal.ZERO, LifeOutcome.UNTOUCHED, null)))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
		assertThat(vidas(curso)).isEqualTo("2 0");
		assertThat(constancias(curso)).isEqualTo(1);
	}

	@Test
	void un_pedido_que_no_puede_ser_no_entra() {
		Curso curso = curso(2, 10);
		UUID a = UUID.randomUUID();

		for (SettlementAdjustment mal : List.of(pedido(curso, a, true, "0", LifeOutcome.LOST),
				pedido(curso, a, false, "0", LifeOutcome.RECOVERED), pedido(curso, a, true, "1", LifeOutcome.RECOVERED),
				pedido(curso, a, true, "0", LifeOutcome.NOT_RECOVERED))) {
			assertThatThrownBy(() -> ajustar(curso, mal)).isInstanceOf(IllegalArgumentException.class);
		}

		assertThat(constancias(curso)).isZero();
	}

	/** Sacar la última avisa como cualquier otro asiento de vidas. */
	@Test
	void sacar_la_ultima_vida_avisa_que_se_agotaron() {
		Curso curso = curso(1, 10);
		UUID a = jugado(curso, true);

		vida(curso, a, false, LifeOutcome.LOST);

		assertThat(oyente.de(curso.alumno()).stream().filter(LivesMoved.class::isInstance).map(LivesMoved.class::cast)
				.map(e -> e.type() + " " + e.quantity())).contains("CHALLENGE_ADJUST_DEBIT -1");
		assertThat(oyente.de(curso.alumno())).filteredOn(LivesExhausted.class::isInstance).hasSize(1);
	}

	@Test
	void dos_revisiones_a_la_vez_no_sacan_dos_vidas() throws Exception {
		Curso curso = curso(3, 10);
		UUID a = jugado(curso, true);

		List<Object> hechos = enFila(curso, () -> vida(curso, a, false, LifeOutcome.LOST),
				() -> vida(curso, a, false, LifeOutcome.LOST));

		assertThat(hechos).containsExactly(-1, 0);
		assertThat(vidas(curso)).isEqualTo("2 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Reservar la última llega primero: el ajuste la encuentra en juego y no la saca. */
	@Test
	void reservar_la_ultima_antes_del_ajuste_la_deja() throws Exception {
		Curso curso = curso(1, 10);
		UUID a = jugado(curso, true);

		List<Object> hechos = enFila(curso, () -> reservar(curso, UUID.randomUUID()),
				() -> vida(curso, a, false, LifeOutcome.LOST));

		assertThat(hechos.get(1)).isEqualTo(0);
		assertThat(vidas(curso)).isEqualTo("1 1");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El ajuste llega primero: ya no hay vida para reservar. */
	@Test
	void reservar_despues_del_ajuste_ya_no_encuentra_vida() throws Exception {
		Curso curso = curso(1, 10);
		UUID a = jugado(curso, true);

		List<Object> hechos = enFila(curso, () -> vida(curso, a, false, LifeOutcome.LOST),
				() -> reservar(curso, UUID.randomUUID()));

		assertThat(hechos.get(1)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.NO_LIVES_LEFT));
		assertThat(vidas(curso)).isEqualTo("0 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Las vidas que ya movieron sus ajustes se suman por intento: en otra cuenta se moverían dos veces. */
	@Test
	void el_de_recuperacion_de_otra_cuenta_no_mueve_vidas() {
		Curso curso = curso(2, 10);
		UUID recuperado = recuperado(curso);
		UUID ajustado = UUID.randomUUID();
		assertThat(vida(curso, ajustado, true, LifeOutcome.RECOVERED)).isEqualTo(1);
		UUID segundo = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO economy_account (id, organization_id, cohort_id, student_id, balance, lives, status,
				    created_at, updated_at)
				VALUES (gen_random_uuid(), ?, ?, ?, 0, 0, 'OPEN', now(), now())""", curso.escuela().id(),
				curso.cohorte().id(), segundo);

		for (SettlementAdjustment mal : List.of(
				new SettlementAdjustment(UUID.randomUUID(), recuperado, curso.cohorte().id(), segundo, true,
						BigDecimal.ZERO, LifeOutcome.RECOVERED, null),
				new SettlementAdjustment(UUID.randomUUID(), ajustado, curso.cohorte().id(), segundo, false,
						BigDecimal.ZERO, LifeOutcome.NOT_RECOVERED, null))) {
			assertThatThrownBy(() -> ajustar(curso, mal)).isInstanceOf(IllegalArgumentException.class)
					.hasMessageContaining("en otra cuenta");
		}

		assertThat(jdbc.queryForObject("SELECT lives FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				Integer.class, curso.cohorte().id(), segundo)).isZero();
		assertThat(constancias(curso)).isEqualTo(1);
	}

	/** Un ajuste que solo mueve la vida también llega tarde si el cierre diario tomó la cuenta primero. */
	@Test
	void solo_la_vida_despues_del_cierre_diario_es_409() throws Exception {
		Curso curso = curso(2, 10);
		UUID a = jugado(curso, true);
		assertThat(jdbc.update("UPDATE courses_enrollment SET active = false WHERE id = ?", curso.inscripcion()))
				.isEqualTo(1);

		List<Object> hechos = enFila(curso, () -> sweep.sweepOrganization(curso.escuela().id()),
				() -> vida(curso, a, false, LifeOutcome.LOST));

		assertThat(hechos.get(0)).isEqualTo(1);
		assertThat(hechos.get(1)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.ACCOUNT_CLOSED));
		assertThat(vidas(curso)).isEqualTo("2 0");
		assertThat(constancias(curso)).isZero();
	}

	/**
	 * Toma la cuenta, larga el primer trabajo y el segundo (cuando el primero ya espera) y la suelta: entran en
	 * ese orden.
	 *
	 * @return lo que devolvió cada uno, o lo que lanzó
	 */
	private List<Object> enFila(Curso curso, Callable<Object> primero, Callable<Object> segundo) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		int[] freno = new int[1];
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM economy_account WHERE cohort_id = ? AND student_id = ? FOR UPDATE",
						curso.cohorte().id(), curso.alumno());
				freno[0] = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
				tomada.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Object> uno = hilos.submit(primero);
			esperando(freno[0], 1);
			Future<Object> dos = hilos.submit(segundo);
			esperando(freno[0], 2);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return List.of(resultado(uno), resultado(dos));
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private static Object resultado(Future<Object> trabajo) throws Exception {
		try {
			return trabajo.get(20, TimeUnit.SECONDS);
		} catch (ExecutionException e) {
			return e.getCause();
		}
	}

	/** Hasta que {@code cuantas} conexiones esperan, directa o indirectamente, a la que tiene la cuenta. */
	private void esperando(int freno, int cuantas) throws InterruptedException {
		int hay = 0;
		for (int i = 0; i < 200 && hay < cuantas; i++) {
			Thread.sleep(25);
			hay = jdbc.queryForObject("""
					WITH RECURSIVE esperan(pid) AS (
					    SELECT pid FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))
					    UNION
					    SELECT a.pid FROM pg_stat_activity a JOIN esperan e ON e.pid = ANY(pg_blocking_pids(a.pid))
					)
					SELECT COUNT(*) FROM esperan""", Integer.class, freno);
		}
		assertThat(hay).as("trabajos esperando la cuenta").isGreaterThanOrEqualTo(cuantas);
	}

	/** Un alumno validado, con esas vidas iniciales y ese máximo en {@code PAR-12}. */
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

	private Object reservar(Curso curso, UUID intento) {
		return en(curso.escuela().id(), transaction,
				() -> stakes.stakeLife(new LifeStake(curso.cohorte().id(), curso.alumno(), intento)));
	}

	private SettlementReceipt liquidar(Curso curso, UUID intento, boolean aprobado, String premio, boolean guardaVida) {
		return en(curso.escuela().id(), transaction, () -> stakes.settle(new ChallengeSettlement(curso.cohorte().id(),
				curso.alumno(), intento, aprobado, new BigDecimal(premio), "Desafío de prueba", guardaVida)));
	}

	/** Un intento con su vida en juego, ya liquidado. */
	private UUID jugado(Curso curso, boolean aprobado) {
		UUID intento = UUID.randomUUID();
		reservar(curso, intento);
		liquidar(curso, intento, aprobado, "0", false);
		return intento;
	}

	/** Un intento de recuperación aprobado, ya cerrado. */
	private UUID recuperado(Curso curso) {
		UUID intento = UUID.randomUUID();
		en(curso.escuela().id(), transaction,
				() -> stakes.recoverLife(new LifeRecovery(curso.cohorte().id(), curso.alumno(), intento)));
		return intento;
	}

	private static SettlementAdjustment pedido(Curso curso, UUID intento, boolean aprobado, String corresponde,
			LifeOutcome vida) {
		return new SettlementAdjustment(UUID.randomUUID(), intento, curso.cohorte().id(), curso.alumno(), aprobado,
				new BigDecimal(corresponde), vida, "Nota corregida");
	}

	private AdjustmentReceipt ajustar(Curso curso, SettlementAdjustment pedido) {
		return en(curso.escuela().id(), transaction, () -> stakes.adjust(pedido));
	}

	/** Una revisión nueva sin monedas: las vidas que movió. */
	private int vida(Curso curso, UUID intento, boolean aprobado, LifeOutcome resultado) {
		return ajustar(curso, pedido(curso, intento, aprobado, "0", resultado)).livesMoved();
	}

	/** "vidas reservadas". */
	private String vidas(Curso curso) {
		return jdbc.queryForObject("SELECT lives || ' ' || reserved_lives FROM economy_account WHERE cohort_id = ?"
				+ " AND student_id = ?", String.class, curso.cohorte().id(), curso.alumno());
	}

	/** Los asientos de vida del alumno, sin las iniciales ni la recuperación. */
	private List<String> asientos(Curso curso) {
		return jdbc.queryForList("SELECT e.type || ' ' || e.quantity FROM economy_life_entry e JOIN economy_account c"
				+ " ON c.id = e.account_id WHERE c.cohort_id = ? AND e.type LIKE 'CHALLENGE%' ORDER BY e.created_at",
				String.class, curso.cohorte().id());
	}

	private int constancias(Curso curso) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM economy_settlement_adjustment a JOIN economy_account c"
				+ " ON c.id = a.account_id WHERE c.cohort_id = ?", Integer.class, curso.cohorte().id());
	}
}
