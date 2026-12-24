package com.aulaquest.economy;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.LifeOutcome;
import com.aulaquest.economy.spi.LifeRecovery;
import com.aulaquest.economy.spi.SettlementAdjustment;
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
 * {@code ChallengeStakes.adjust}: las monedas de un intento cuya nota cambió de veredicto
 * ({@code docs/specs/challenges-notas/spec.md}, "La cuenta de las monedas"). Cada fila de la tabla de casos, con
 * un premio de 100, tiene su test; el premio de otro intento ({@code B}) lo calcula {@code challenges} y acá llega
 * ya restado.
 */
@IntegrationTest
class AjusteDeLiquidacionIT {

	private final TestOrganizations organizations;
	private final ChallengeStakes stakes;
	private final EconomyLedger ledger;
	private final AccountSweep sweep;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	/** Cuándo soltó {@code enFila} la cuenta. */
	private Instant soltado;

	@Autowired
	AjusteDeLiquidacionIT(TestOrganizations organizations, ChallengeStakes stakes, EconomyLedger ledger,
			AccountSweep sweep, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.stakes = stakes;
		this.ledger = ledger;
		this.sweep = sweep;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void sube_lo_que_no_habia_cobrado() {
		Curso curso = curso();
		UUID a = liquidado(curso, false, "0");

		AdjustmentReceipt recibo = ajustar(curso, a, true, "100");

		assertThat(montos(recibo)).isEqualTo("100.00 100.00");
		assertThat(saldo(curso)).isEqualByComparingTo("100");
		assertThat(asientos(curso)).containsExactly("CHALLENGE_ADJUST_CREDIT 100.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void baja_sin_haber_gastado_y_saca_todo() {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");

		assertThat(montos(ajustar(curso, a, false, "0"))).isEqualTo("-100.00 0.00");
		assertThat(saldo(curso)).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void baja_con_el_saldo_gastado_y_saca_solo_lo_que_hay() {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		gastar(curso, "70");

		assertThat(montos(ajustar(curso, a, false, "0"))).isEqualTo("-30.00 70.00");
		assertThat(saldo(curso)).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void vuelve_a_aprobar_y_cobra_solo_lo_que_le_habian_sacado() {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		gastar(curso, "70");
		ajustar(curso, a, false, "0");

		assertThat(montos(ajustar(curso, a, true, "100"))).isEqualTo("30.00 100.00");
		assertThat(saldo(curso)).isEqualByComparingTo("30");
		assertThat(pagadoPorDesafios(curso)).isEqualByComparingTo("100");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Dos filas: de 40 a 45 no cambia el veredicto y {@code challenges} no llama, así que lo ganado en otro
	 * desafío queda; al volver a aprobar (45 a 70) cobra 30 y esas 50 no se tocan.
	 */
	@Test
	void lo_ganado_en_otro_desafio_no_se_toca_y_al_volver_cobra_treinta() {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		gastar(curso, "70");
		ajustar(curso, a, false, "0");
		liquidado(curso, true, "50");
		assertThat(saldo(curso)).isEqualByComparingTo("50");

		assertThat(montos(ajustar(curso, a, true, "100"))).isEqualTo("30.00 100.00");
		assertThat(saldo(curso)).isEqualByComparingTo("80");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** B aprueba con A sin recuperar 70: le corresponden 30, al cerrar o al corregirlo, y el desafío paga 100. */
	@Test
	void otro_intento_del_desafio_cobra_solo_lo_que_falta() {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		UUID b = liquidado(curso, false, "0");
		gastar(curso, "70");
		ajustar(curso, a, false, "0");

		assertThat(montos(ajustar(curso, b, true, "30"))).isEqualTo("30.00 30.00");
		assertThat(pagadoPorDesafios(curso)).isEqualByComparingTo("100");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Sigue aprobado y el máximo solo dejó pagar 60: aunque se llamara, no entra nada. */
	@Test
	void con_el_saldo_en_el_maximo_no_entra_nada_y_queda_la_constancia() {
		Curso curso = curso();
		Economia.llenar(jdbc, curso.cohorte().id(), curso.alumno(), "9999999939.99");
		UUID a = liquidado(curso, true, "100");

		assertThat(montos(ajustar(curso, a, true, "100"))).isEqualTo("0.00 60.00");
		assertThat(asientos(curso)).containsExactly("CHALLENGE_CREDIT 60.00");
		assertThat(constancias(curso)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void baja_el_que_el_maximo_habia_cortado_y_saca_lo_que_de_verdad_pago() {
		Curso curso = curso();
		Economia.llenar(jdbc, curso.cohorte().id(), curso.alumno(), "9999999939.99");
		UUID a = liquidado(curso, true, "100");

		assertThat(montos(ajustar(curso, a, false, "0"))).isEqualTo("-60.00 0.00");
		assertThat(saldo(curso)).isEqualByComparingTo("9999999939.99");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void aprobado_nunca_saca_aunque_corresponda_menos_de_lo_pagado() {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");

		assertThat(montos(ajustar(curso, a, true, "70"))).isEqualTo("0.00 100.00");
		assertThat(saldo(curso)).isEqualByComparingTo("100");
	}

	@Test
	void la_misma_revision_no_mueve_de_nuevo_y_con_otro_contenido_es_409() {
		Curso curso = curso();
		Curso otro = curso();
		UUID a = liquidado(curso, true, "100");
		gastar(curso, "70");
		SettlementAdjustment pedido = pedido(curso, UUID.randomUUID(), a, false, "0");
		AdjustmentReceipt primera = ajustar(curso, pedido);

		AdjustmentReceipt repetida = ajustar(curso, pedido);

		assertThat(repetida.repeated()).isTrue();
		assertThat(montos(repetida)).isEqualTo(montos(primera));
		assertThat(constancias(curso)).isEqualTo(1);
		for (SettlementAdjustment distinto : List.of(pedido(curso, pedido.revisionId(), a, true, "0"),
				pedido(curso, pedido.revisionId(), a, true, "100"),
				pedido(curso, pedido.revisionId(), UUID.randomUUID(), false, "0"))) {
			conflicto(() -> ajustar(curso, distinto));
		}
		// Otra cuenta con la misma revisión, en la misma organización: también 409.
		UUID segundo = otroAlumno(curso);
		conflicto(() -> ajustar(curso, new SettlementAdjustment(pedido.revisionId(), a, curso.cohorte().id(), segundo,
				false, BigDecimal.ZERO, LifeOutcome.UNTOUCHED, null)));
		// En otra organización, el mismo id es otra revisión.
		assertThat(ajustar(otro, pedido(otro, pedido.revisionId(), UUID.randomUUID(), true, "10")).repeated()).isFalse();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Sin nada que mover también queda constancia: la misma revisión, más tarde, no saca lo que entró después. */
	@Test
	void una_revision_que_no_movio_nada_queda_hecha() {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		gastar(curso, "100");
		SettlementAdjustment pedido = pedido(curso, UUID.randomUUID(), a, false, "0");
		assertThat(montos(ajustar(curso, pedido))).isEqualTo("0.00 100.00");
		liquidado(curso, true, "50");

		AdjustmentReceipt repetida = ajustar(curso, pedido);

		assertThat(repetida.repeated()).isTrue();
		assertThat(saldo(curso)).isEqualByComparingTo("50");
		assertThat(constancias(curso)).isEqualTo(1);
	}

	/** Como {@code settle}: la cuenta cerrada de quien cursa (se perdió el aviso de la reinscripción) se reabre. */
	@Test
	void reabre_la_cuenta_cerrada_de_quien_cursa() {
		Curso curso = curso();
		UUID a = liquidado(curso, false, "0");
		jdbc.update("UPDATE economy_account SET status = 'UNENROLLED', closed_at = now() WHERE cohort_id = ?",
				curso.cohorte().id());

		assertThat(montos(ajustar(curso, a, true, "100"))).isEqualTo("100.00 100.00");
		assertThat(estado(curso)).isEqualTo("OPEN");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void con_el_alumno_retirado_o_la_cohorte_archivada_es_409_y_no_cambia_nada() {
		Curso retirado = curso();
		Curso archivado = curso();
		for (Curso curso : List.of(retirado, archivado)) {
			UUID a = liquidado(curso, true, "100");
			SettlementAdjustment hecho = pedido(curso, UUID.randomUUID(), a, true, "100");
			ajustar(curso, hecho);
			if (curso == retirado) {
				Economia.retirar(curso.docente(), curso.inscripcion());
			} else {
				Economia.archivar(curso.docente(), curso.cohorte(), curso.inscripcion());
			}

			assertThatThrownBy(() -> ajustar(curso, a, false, "0")).isInstanceOfSatisfying(ProblemException.class,
					e -> assertThat(e.type()).isEqualTo(ProblemType.ACCOUNT_CLOSED));
			// También cuando no habría nada que mover.
			assertThatThrownBy(() -> ajustar(curso, a, true, "100")).isInstanceOfSatisfying(ProblemException.class,
					e -> assertThat(e.type()).isEqualTo(ProblemType.ACCOUNT_CLOSED));
			assertThat(saldo(curso)).isEqualByComparingTo("100");
			assertThat(constancias(curso)).isEqualTo(1);
			// La que ya se había hecho se sigue pudiendo repetir, como la liquidación.
			assertThat(ajustar(curso, hecho).repeated()).isTrue();
		}
	}

	@Test
	void un_pedido_mal_armado_no_entra() {
		Curso curso = curso();
		UUID a = UUID.randomUUID();
		for (Callable<Object> mal : List.<Callable<Object>>of(() -> ajustar(curso, a, false, "1"),
				() -> ajustar(curso, a, true, "-1"), () -> ajustar(curso, a, true, "0.001"),
				() -> ajustar(curso, new SettlementAdjustment(UUID.randomUUID(), a, curso.cohorte().id(), curso.alumno(),
						true, BigDecimal.ZERO, LifeOutcome.LOST, null)))) {
			assertThatThrownBy(mal::call).isInstanceOf(IllegalArgumentException.class);
		}
		assertThat(constancias(curso)).isZero();
	}

	/** El intento es de una cuenta: liquidado en ella, ajustarlo en otra pagaría otra vez. */
	@Test
	void el_liquidado_en_otra_cuenta_no_se_ajusta() {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		UUID segundo = otroAlumno(curso);

		enOtraCuenta(() -> ajustar(curso, ajeno(curso, segundo, a)));

		sinNada(curso, segundo, 0);
	}

	@Test
	void el_recuperado_en_otra_cuenta_no_se_ajusta() {
		Curso curso = curso();
		UUID a = UUID.randomUUID();
		en(curso.escuela().id(), transaction,
				() -> stakes.recoverLife(new LifeRecovery(curso.cohorte().id(), curso.alumno(), a)));
		UUID segundo = otroAlumno(curso);

		enOtraCuenta(() -> ajustar(curso, ajeno(curso, segundo, a)));

		sinNada(curso, segundo, 0);
	}

	/** Solo ajustado, sin liquidar: ni se ajusta, ni se liquida, ni se recupera en otra cuenta. */
	@Test
	void el_ajustado_en_una_cuenta_no_se_mueve_en_otra() {
		Curso curso = curso();
		UUID a = UUID.randomUUID();
		UUID segundo = otroAlumno(curso);
		ajustar(curso, ajeno(curso, segundo, a));

		enOtraCuenta(() -> ajustar(curso, a, true, "100"));
		enOtraCuenta(() -> en(curso.escuela().id(), transaction, () -> stakes.settle(new ChallengeSettlement(
				curso.cohorte().id(), curso.alumno(), a, true, new BigDecimal("100"), null))));
		conflicto(() -> en(curso.escuela().id(), transaction,
				() -> stakes.recoverLife(new LifeRecovery(curso.cohorte().id(), curso.alumno(), a))));

		assertThat(saldo(curso)).isZero();
		assertThat(asientos(curso)).containsExactly("CHALLENGE_ADJUST_CREDIT 100.00");
		assertThat(constancias(curso)).isEqualTo(1);
	}

	private static SettlementAdjustment ajeno(Curso curso, UUID alumno, UUID intento) {
		return new SettlementAdjustment(UUID.randomUUID(), intento, curso.cohorte().id(), alumno, true,
				new BigDecimal("100"), LifeOutcome.UNTOUCHED, null);
	}

	private static void enOtraCuenta(Callable<Object> trabajo) {
		assertThatThrownBy(trabajo::call).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("en otra cuenta");
	}

	private void sinNada(Curso curso, UUID alumno, int ajustes) {
		assertThat(jdbc.queryForObject("SELECT balance FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				BigDecimal.class, curso.cohorte().id(), alumno)).isZero();
		assertThat(constancias(curso)).isEqualTo(ajustes);
	}

	/** Gastar toma la cuenta primero: el ajuste saca lo que quedó y el saldo no es negativo. */
	@Test
	void un_gasto_antes_del_ajuste_le_deja_menos_para_sacar() throws Exception {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");

		List<Object> hechos = enFila(curso, () -> {
			gastar(curso, "80");
			return "gastado";
		}, () -> ajustar(curso, a, false, "0"));

		assertThat(montos((AdjustmentReceipt) hechos.get(1))).isEqualTo("-20.00 80.00");
		assertThat(saldo(curso)).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El ajuste toma la cuenta primero: el gasto ya no alcanza. */
	@Test
	void un_gasto_despues_del_ajuste_ya_no_alcanza() throws Exception {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");

		List<Object> hechos = enFila(curso, () -> ajustar(curso, a, false, "0"), () -> {
			gastar(curso, "80");
			return "gastado";
		});

		assertThat(hechos.get(1)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.INSUFFICIENT_FUNDS));
		assertThat(saldo(curso)).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Liquidar otro intento del alumno mientras se ajusta este: los dos entran sobre el saldo que dejó el otro. */
	@Test
	void liquidar_otro_intento_a_la_vez_no_pisa_el_saldo() throws Exception {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");

		List<Object> hechos = enFila(curso, () -> liquidado(curso, true, "50"), () -> ajustar(curso, a, false, "0"));

		assertThat(montos((AdjustmentReceipt) hechos.get(1))).isEqualTo("-100.00 0.00");
		assertThat(saldo(curso)).isEqualByComparingTo("50");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Dos revisiones del mismo intento a la vez: la segunda ve lo que sacó la primera. */
	@Test
	void dos_revisiones_a_la_vez_no_sacan_dos_veces() throws Exception {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		liquidado(curso, true, "100");

		List<Object> hechos = enFila(curso, () -> ajustar(curso, a, false, "0"), () -> ajustar(curso, a, false, "0"));

		assertThat(montos((AdjustmentReceipt) hechos.get(1))).isEqualTo("0.00 0.00");
		assertThat(saldo(curso)).isEqualByComparingTo("100");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void la_misma_revision_dos_veces_a_la_vez_deja_un_solo_asiento() throws Exception {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		SettlementAdjustment pedido = pedido(curso, UUID.randomUUID(), a, false, "0");

		List<Object> hechos = enFila(curso, () -> ajustar(curso, pedido), () -> ajustar(curso, pedido));

		assertThat(((AdjustmentReceipt) hechos.get(1)).repeated()).isTrue();
		assertThat(constancias(curso)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El cierre diario toma la cuenta primero (se había perdido el retiro): el ajuste es 409 y no mueve nada. */
	@Test
	void si_el_cierre_diario_llega_antes_el_ajuste_es_409() throws Exception {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		perderRetiro(curso);

		List<Object> hechos = enFila(curso, () -> sweep.sweepOrganization(curso.escuela().id()),
				() -> ajustar(curso, a, false, "0"));

		assertThat(hechos.get(0)).isEqualTo(1);
		assertThat(hechos.get(1)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.ACCOUNT_CLOSED));
		assertThat(saldo(curso)).isEqualByComparingTo("100");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void si_el_ajuste_llega_antes_que_el_cierre_diario_entran_los_dos() throws Exception {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");
		perderRetiro(curso);

		List<Object> hechos = enFila(curso, () -> ajustar(curso, a, false, "0"),
				() -> sweep.sweepOrganization(curso.escuela().id()));

		assertThat(hechos.get(1)).isEqualTo(1);
		assertThat(saldo(curso)).isZero();
		assertThat(estado(curso)).isEqualTo("UNENROLLED");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El asiento y la constancia llevan la hora de después de tener la cuenta. */
	@Test
	void la_hora_es_la_de_despues_del_bloqueo() throws Exception {
		Curso curso = curso();
		UUID a = liquidado(curso, true, "100");

		enFila(curso, () -> ajustar(curso, a, false, "0"), null);

		assertThat(hora("SELECT e.created_at FROM economy_coin_entry e JOIN economy_account c ON c.id = e.account_id"
				+ " WHERE c.cohort_id = ? AND e.type = 'CHALLENGE_ADJUST_DEBIT'", curso)).isAfterOrEqualTo(soltado);
		assertThat(hora("SELECT a.created_at FROM economy_settlement_adjustment a JOIN economy_account c"
				+ " ON c.id = a.account_id WHERE c.cohort_id = ?", curso)).isAfterOrEqualTo(soltado);
	}

	/**
	 * Toma la cuenta, larga el primer trabajo y el segundo (cuando el primero ya espera) y la suelta: entran en
	 * ese orden. Con uno solo, la retiene un segundo antes de soltarla.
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
			Future<Object> dos = null;
			if (segundo == null) {
				Thread.sleep(1000);
			} else {
				dos = hilos.submit(segundo);
				esperando(freno[0], 2);
			}
			soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return dos == null ? List.of(resultado(uno)) : List.of(resultado(uno), resultado(dos));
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

	private Curso curso() {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, 0, 10);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		UUID inscripcion = Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		return new Curso(escuela, docente, cohorte, escuela.user(Role.STUDENT).id(), inscripcion);
	}

	private record Curso(TestOrganization escuela, RestTestClient docente, Economia.Cohorte cohorte, UUID alumno,
			UUID inscripcion) {
	}

	/** Un segundo alumno de la cohorte, con su cuenta puesta con SQL y su inscripción real. */
	private UUID otroAlumno(Curso curso) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO economy_account (id, organization_id, cohort_id, student_id, balance, lives, status,
				    created_at, updated_at)
				VALUES (gen_random_uuid(), ?, ?, ?, 0, 0, 'OPEN', now(), now())""", curso.escuela().id(),
				curso.cohorte().id(), id);
		return id;
	}

	private UUID liquidado(Curso curso, boolean aprobado, String premio) {
		UUID intento = UUID.randomUUID();
		en(curso.escuela().id(), transaction, () -> stakes.settle(new ChallengeSettlement(curso.cohorte().id(),
				curso.alumno(), intento, aprobado, new BigDecimal(premio), "Desafío de prueba")));
		return intento;
	}

	private void gastar(Curso curso, String monto) {
		en(curso.escuela().id(), transaction, () -> ledger.charge(
				EconomiaSpiIT.cobro(curso.cohorte().id(), curso.alumno(), monto, UUID.randomUUID())));
	}

	private static SettlementAdjustment pedido(Curso curso, UUID revision, UUID intento, boolean aprobado,
			String corresponde) {
		return new SettlementAdjustment(revision, intento, curso.cohorte().id(), curso.alumno(), aprobado,
				new BigDecimal(corresponde), LifeOutcome.UNTOUCHED, "Nota corregida");
	}

	private AdjustmentReceipt ajustar(Curso curso, UUID intento, boolean aprobado, String corresponde) {
		return ajustar(curso, pedido(curso, UUID.randomUUID(), intento, aprobado, corresponde));
	}

	private AdjustmentReceipt ajustar(Curso curso, SettlementAdjustment pedido) {
		return en(curso.escuela().id(), transaction, () -> stakes.adjust(pedido));
	}

	private void conflicto(Callable<Object> trabajo) {
		assertThatThrownBy(trabajo::call).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
	}

	private void perderRetiro(Curso curso) {
		assertThat(jdbc.update("UPDATE courses_enrollment SET active = false WHERE id = ?", curso.inscripcion()))
				.isEqualTo(1);
	}

	/** "movido pagado", con dos decimales. */
	private static String montos(AdjustmentReceipt recibo) {
		assertThat(recibo.livesMoved()).isZero();
		return recibo.coinsMoved().toPlainString() + " " + recibo.coinsKept().toPlainString();
	}

	private BigDecimal saldo(Curso curso) {
		return jdbc.queryForObject("SELECT balance FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				BigDecimal.class, curso.cohorte().id(), curso.alumno());
	}

	private String estado(Curso curso) {
		return jdbc.queryForObject("SELECT status FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				String.class, curso.cohorte().id(), curso.alumno());
	}

	/** Los asientos de monedas del alumno, sin el que pone el test para llenar la cuenta. */
	private List<String> asientos(Curso curso) {
		return jdbc.queryForList("SELECT e.type || ' ' || e.amount FROM economy_coin_entry e JOIN economy_account c"
				+ " ON c.id = e.account_id WHERE c.cohort_id = ? AND e.type <> 'MANUAL_GRANT_CREDIT'"
				+ " ORDER BY e.created_at", String.class, curso.cohorte().id());
	}

	private BigDecimal pagadoPorDesafios(Curso curso) {
		return jdbc.queryForObject("SELECT SUM(e.amount) FROM economy_coin_entry e JOIN economy_account c"
				+ " ON c.id = e.account_id WHERE c.cohort_id = ? AND e.type LIKE 'CHALLENGE%'", BigDecimal.class,
				curso.cohorte().id());
	}

	private int constancias(Curso curso) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM economy_settlement_adjustment a JOIN economy_account c"
				+ " ON c.id = a.account_id WHERE c.cohort_id = ?", Integer.class, curso.cohorte().id());
	}

	private Instant hora(String sql, Curso curso) {
		return jdbc.queryForObject(sql, Timestamp.class, curso.cohorte().id()).toInstant();
	}
}
