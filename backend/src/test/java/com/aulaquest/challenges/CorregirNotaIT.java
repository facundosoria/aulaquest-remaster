package com.aulaquest.challenges;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.OpeningDecision;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.challenges.spi.event.ChallengeResultChanged;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.economy.spi.Charge;
import com.aulaquest.economy.spi.ChargeKind;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemKind;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Correcciones.docente;
import static com.aulaquest.challenges.Correcciones.id;
import static com.aulaquest.challenges.Correcciones.pedido;
import static com.aulaquest.challenges.Correcciones.persona;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Corregir la nota de un intento ({@code docs/specs/challenges-notas/spec.md}, criterios 7 a 13, 18, 19 y 30 a 33, y la
 * tabla de monedas), por el servicio. Los endpoints son de la segunda mitad de T3.
 */
@IntegrationTest
@RecordApplicationEvents
class CorregirNotaIT {

	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final RestTestClient http;
	private final DesafiosIT.Contenido contenido;
	private final CondicionAperturaIT.Condicion condicion;
	private final EconomyLedger ledger;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final Correcciones notas;
	private final List<UUID> programados = new CopyOnWriteArrayList<>();

	@Autowired
	private ApplicationEvents eventos;

	@Autowired
	CorregirNotaIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			DesafiosIT.Contenido contenido, CondicionAperturaIT.Condicion condicion, GradeCorrector corrector,
			EconomyLedger ledger, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.http = http;
		this.contenido = contenido;
		this.condicion = condicion;
		this.ledger = ledger;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.notas = new Correcciones(corrector, jdbc, transactions);
	}

	@AfterEach
	void dejarAbrirTodo() {
		programados.forEach(condicion::olvidar);
	}

	/** Criterio 7. */
	@Test
	void de_desaprobado_a_aprobado_paga_el_premio_da_la_experiencia_y_aprueba_el_resultado() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 50);
		UUID a = id(intentar(curso.alumno(), desafio));

		GradeCorrector.Correction hecho = notas.corregir(curso, a, "70");

		assertThat(hecho.revision()).isEqualTo(1);
		assertThat(hecho.coinsMoved()).isEqualByComparingTo("100");
		assertThat(hecho.xpMoved()).isEqualTo(175);
		assertThat(hecho.resultStatus()).isEqualTo(ChallengeResultStatus.PASSED);
		assertThat(hecho.before().passed()).isFalse();
		assertThat(hecho.after().score()).isEqualByComparingTo("70");
		assertThat(hecho.after().gradeNotice()).isNull();
		assertThat(notas.intento(a)).containsEntry("score", "70.00").containsEntry("passed", true)
				.containsEntry("coins_awarded", 100).containsEntry("xp_awarded", 175).containsEntry("revision", 1);
		assertThat(notas.resultado(desafio)).containsEntry("status", "PASSED").containsEntry("score", "70.00");
		assertThat(notas.resultado(desafio).get("first_passed_at")).isNotNull();
		assertThat(notas.saldo(curso)).isEqualTo("100.00");
		assertThat(eventos.stream(AttemptCorrected.class).filter(e -> e.attemptId().equals(a))).singleElement()
				.satisfies(e -> assertThat(e.annulled()).isFalse());
		assertThat(eventos.stream(ChallengeResultChanged.class)
				.filter(e -> e.challengeId().equals(desafio) && e.status() == ChallengeResultStatus.PASSED)).hasSize(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * El saldo máximo cortó el premio: el intento dice 100 y la cuenta recibió 60. Lo ya pagado sale de los asientos
	 * de {@code economy}, así que bajar saca 60 y no queda nada sin recuperar.
	 */
	@Test
	void si_el_maximo_habia_cortado_el_premio_se_saca_lo_pagado_y_no_lo_que_dice_el_intento() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 70);
		llenar(curso, "9999999939.99");
		UUID a = id(intentar(curso.alumno(), desafio));
		assertThat(notas.intento(a)).containsEntry("coins_awarded", 100);

		GradeCorrector.Correction baja = notas.corregir(curso, a, "40");

		assertThat(baja.coinsMoved()).isEqualByComparingTo("-60");
		assertThat(baja.coinsNotRecovered()).isZero();
		assertThat(notas.intento(a)).containsEntry("coins_awarded", 0).containsEntry("unrecovered", "0.00");
		assertThat(notas.saldo(curso)).isEqualTo("9999999939.99");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Deja el saldo en {@code monto}, con su asiento, para que el premio choque con el máximo. */
	private void llenar(Desafios.Curso curso, String monto) {
		assertThat(jdbc.update("""
				INSERT INTO economy_coin_entry (id, organization_id, account_id, type, amount, balance_after, reference_id,
				    created_at)
				SELECT gen_random_uuid(), organization_id, id, 'MANUAL_GRANT_CREDIT', CAST(? AS numeric),
				    balance + CAST(? AS numeric), gen_random_uuid(), clock_timestamp()
				FROM economy_account WHERE cohort_id = ? AND student_id = ?""", monto, monto, curso.cohorte().id(),
				curso.alumnoId())).isEqualTo(1);
		jdbc.update("UPDATE economy_account SET balance = balance + CAST(? AS numeric) WHERE cohort_id = ?"
				+ " AND student_id = ?", monto, curso.cohorte().id(), curso.alumnoId());
	}

	/** Criterio 8 y la primera mitad del 9: baja con el saldo gastado, y al volver cobra solo lo que le sacaron. */
	@Test
	void baja_con_el_saldo_gastado_y_al_volver_a_aprobar_cobra_solo_lo_que_le_sacaron() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 70);
		UUID a = id(intentar(curso.alumno(), desafio));
		gastar(curso, "70");

		GradeCorrector.Correction baja = notas.corregir(curso, a, "40");

		assertThat(baja.coinsMoved()).isEqualByComparingTo("-30");
		assertThat(baja.coinsNotRecovered()).isEqualByComparingTo("70");
		assertThat(baja.xpMoved()).isEqualTo(-175);
		assertThat(notas.saldo(curso)).isEqualTo("0.00");
		assertThat(notas.intento(a)).containsEntry("coins_awarded", 70).containsEntry("unrecovered", "70.00")
				.containsEntry("xp_awarded", 0);
		// Sin reintentos, el único intento desaprobado deja el desafío desaprobado.
		assertThat(notas.resultado(desafio)).containsEntry("status", "FAILED").containsEntry("first_passed_at", null);

		GradeCorrector.Correction vuelve = notas.corregir(curso, a, "70");

		assertThat(vuelve.coinsMoved()).isEqualByComparingTo("30");
		assertThat(vuelve.coinsNotRecovered()).isEqualByComparingTo("0");
		assertThat(notas.intento(a)).containsEntry("coins_awarded", 100).containsEntry("unrecovered", "0.00");
		assertThat(notas.saldo(curso)).isEqualTo("30.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** La tabla: baja sin gastar, y el aprobado que sube o baja sin cambiar de veredicto no toca la cuenta. */
	@Test
	void baja_sin_haber_gastado_saca_todo_y_un_desaprobado_que_cambia_de_nota_no_toca_la_cuenta() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));

		assertThat(notas.corregir(curso, a, "40").coinsMoved()).isEqualByComparingTo("-100");
		GradeCorrector.Correction sigue = notas.corregir(curso, a, "45");

		assertThat(sigue.coinsMoved()).isZero();
		assertThat(sigue.livesMoved()).isZero();
		assertThat(notas.saldo(curso)).isEqualTo("0.00");
		assertThat(notas.ajustes(a)).isEqualTo(1);
		assertThat(notas.revisiones(a)).isEqualTo(2);
	}

	/** Criterio 9, la segunda mitad: lo ganado en otro desafío no se toca. */
	@Test
	void lo_ganado_en_otro_desafio_no_se_toca_y_al_volver_cobra_treinta() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));
		gastar(curso, "70");
		notas.corregir(curso, a, "40");
		intentar(curso.alumno(), publicado(curso, contenido, Map.of("coins", 50), 80));

		assertThat(notas.corregir(curso, a, "45").coinsMoved()).isZero();
		assertThat(notas.saldo(curso)).isEqualTo("50.00");
		assertThat(notas.corregir(curso, a, "70").coinsMoved()).isEqualByComparingTo("30");

		assertThat(notas.saldo(curso)).isEqualTo("80.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** La tabla, "o aprueba otro intento": B cobra 30, y corregir A después no paga de más. */
	@Test
	void otro_intento_cobra_solo_lo_no_recuperado_y_nunca_se_pagan_mas_de_cien() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 70, 90);
		UUID a = id(intentar(curso.alumno(), desafio));
		gastar(curso, "70");
		notas.corregir(curso, a, "40");

		Map<String, Object> b = intentar(curso.alumno(), desafio);
		assertThat(b).containsEntry("coinsAwarded", 30);
		GradeCorrector.Correction sube = notas.corregir(curso, a, "70");

		assertThat(sube.coinsMoved()).isZero();
		assertThat(sube.otherPassedAttempt()).isTrue();
		assertThat(notas.intento(a)).containsEntry("coins_awarded", 70).containsEntry("unrecovered", "0.00")
				.containsEntry("xp_awarded", 0).containsEntry("rewards_suppressed", true);
		assertThat(notas.saldo(curso)).isEqualTo("30.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 11 y las dos últimas filas: con el saldo máximo solo entraron 60, y al bajar salen esas 60. */
	@Test
	void sin_cambio_de_veredicto_solo_cambia_la_experiencia_y_al_bajar_sale_lo_que_de_verdad_entro() {
		Desafios.Curso curso = curso();
		UUID primero = id(intentar(curso.alumno(), desafio(curso, 70)));
		llenarHastaDejarLugarPara(curso, "60", "100");
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));
		String lleno = notas.saldo(curso);

		GradeCorrector.Correction sube = notas.corregir(curso, a, "90");

		assertThat(sube.coinsMoved()).isZero();
		assertThat(sube.xpMoved()).isEqualTo(50);
		assertThat(notas.ajustes(a)).isZero();
		assertThat(notas.saldo(curso)).isEqualTo(lleno);
		assertThat(notas.corregir(curso, a, "40").coinsMoved()).isEqualByComparingTo("-60");
		assertThat(notas.intento(a)).containsEntry("coins_awarded", 0).containsEntry("unrecovered", "0.00");
		assertThat(notas.intento(primero)).containsEntry("revision", 0);
	}

	/** Criterio 10, y que {@code life_lost} dice cómo quedó después de todas las revisiones, no lo de la última. */
	@Test
	void la_vida_perdida_se_recupera_al_aprobar_y_lo_anotado_es_el_acumulado() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 10, 20);
		intentar(curso.alumno(), desafio);
		UUID b = id(intentar(curso.alumno(), desafio));
		assertThat(notas.vidas(curso)).isEqualTo("2 0");
		// Con el máximo por debajo de lo que tiene, aprobar no la devuelve y sigue anotada como perdida.
		vidasDeLaOrganizacion(curso, 2);

		GradeCorrector.Correction sinLugar = notas.corregir(curso, b, "80");

		assertThat(sinLugar.livesMoved()).isZero();
		assertThat(notas.intento(b)).containsEntry("life_lost", true).containsEntry("passed", true);
		assertThat(notas.corregir(curso, b, "20").livesMoved()).isZero();
		assertThat(notas.intento(b)).containsEntry("life_lost", true);
		vidasDeLaOrganizacion(curso, 10);
		assertThat(notas.corregir(curso, b, "80").livesMoved()).isEqualTo(1);
		assertThat(notas.intento(b)).containsEntry("life_lost", false);
		assertThat(notas.vidas(curso)).isEqualTo("3 0");
		assertThat(notas.corregir(curso, b, "20").livesMoved()).isEqualTo(-1);
		assertThat(notas.intento(b)).containsEntry("life_lost", true);
		assertThat(notas.vidas(curso)).isEqualTo("2 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 33: baja el que pagó y queda otro aprobado. */
	@Test
	void al_bajar_el_que_pago_sigue_aprobado_con_la_fecha_del_otro_y_el_premio_no_pasa() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 10, 80, 90);
		intentar(curso.alumno(), desafio);
		UUID pago = id(intentar(curso.alumno(), desafio));
		UUID otro = id(intentar(curso.alumno(), desafio));

		GradeCorrector.Correction baja = notas.corregir(curso, pago, "30");

		assertThat(baja.resultStatus()).isEqualTo(ChallengeResultStatus.PASSED);
		assertThat(baja.otherPassedAttempt()).isTrue();
		assertThat(baja.coinsMoved()).isEqualByComparingTo("-100");
		assertThat(baja.livesMoved()).isEqualTo(-1);
		assertThat(notas.intento(pago)).containsEntry("life_lost", true).containsEntry("coins_awarded", 0);
		assertThat(notas.intento(otro)).containsEntry("coins_awarded", 0).containsEntry("revision", 0);
		assertThat(notas.resultado(desafio)).containsEntry("status", "PASSED").containsEntry("score", "90.00")
				.containsEntry("counted_attempt_id", otro);
		assertThat(notas.resultado(desafio).get("first_passed_at")).isEqualTo(jdbc.queryForObject(
				"SELECT closed_at FROM challenges_attempt WHERE id = ?", Timestamp.class, otro));
		assertThat(eventos.stream(ChallengeResultChanged.class)
				.filter(e -> e.challengeId().equals(desafio) && e.previousStatus() == ChallengeResultStatus.PASSED))
				.isEmpty();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Decisión 708: sin cambio de veredicto, el que cobró sigue siendo el que cobró aunque haya otro aprobado. */
	@Test
	void sin_cambio_de_veredicto_el_que_cobro_conserva_su_experiencia_aunque_haya_otro_aprobado() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 70, 80);
		UUID pago = id(intentar(curso.alumno(), desafio));
		intentar(curso.alumno(), desafio);

		GradeCorrector.Correction sube = notas.corregir(curso, pago, "90");

		assertThat(sube.otherPassedAttempt()).isTrue();
		assertThat(sube.xpMoved()).isEqualTo(50);
		assertThat(notas.intento(pago)).containsEntry("xp_awarded", 225).containsEntry("rewards_suppressed", false);
	}

	/**
	 * Decisión 709: el que pasa a aprobado al corregirlo lo está desde la corrección, no desde que se cerró el intento, y
	 * esa fecha no se adelanta al corregirlo otra vez.
	 */
	@Test
	void la_fecha_de_aprobado_es_la_de_la_correccion_y_no_se_adelanta_despues() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 50);
		UUID a = id(intentar(curso.alumno(), desafio));
		Timestamp cerrado = jdbc.queryForObject("SELECT closed_at FROM challenges_attempt WHERE id = ?", Timestamp.class, a);

		notas.corregir(curso, a, "70");
		Timestamp aprobado = (Timestamp) notas.resultado(desafio).get("first_passed_at");

		assertThat(aprobado).isAfter(cerrado);
		notas.corregir(curso, a, "90");
		assertThat(notas.resultado(desafio).get("first_passed_at")).isEqualTo(aprobado);
	}

	/** Sin otro intento aprobado, la baja no dice que lo haya: es lo que el docente ve antes de confirmar. */
	@Test
	void al_bajar_el_unico_aprobado_no_dice_que_haya_otro() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));

		assertThat(notas.corregir(curso, a, "40").otherPassedAttempt()).isFalse();
	}

	/** Criterios 31 y 32 con la corrección de verdad. */
	@Test
	void con_un_intento_abierto_lo_que_se_decide_al_cerrarlo_sale_de_la_correccion() {
		Desafios.Curso curso = curso();
		UUID bajado = desafio(curso, 80, 90);
		UUID a = id(intentar(curso.alumno(), bajado));
		UUID abierto = Desafios.id(abrir(curso.alumno(), bajado).expectStatus().isCreated());
		notas.corregir(curso, a, "40");

		assertThat(body(entregar(curso.alumno(), abierto).expectStatus().isOk())).containsEntry("coinsAwarded", 100);

		UUID subido = desafio(curso, 10, 20);
		UUID c = id(intentar(curso.alumno(), subido));
		UUID enJuego = Desafios.id(abrir(curso.alumno(), subido).expectStatus().isCreated());
		notas.corregir(curso, c, "80");
		assertThat(body(entregar(curso.alumno(), enJuego).expectStatus().isOk())).containsEntry("lifeLost", false);
		assertThat(notas.corregir(curso, enJuego, "80").livesMoved()).isZero();
		assertThat(notas.corregir(curso, enJuego, "20").livesMoved()).isZero();
		assertThat(notas.vidas(curso)).isEqualTo("3 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 30. */
	@Test
	void el_de_recuperacion_no_mueve_monedas_ni_experiencia_y_se_le_saca_y_devuelve_la_vida() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 80);
		programados.add(desafio);
		condicion.programar(desafio, OpeningDecision.allowRecovery());
		vidasDeLaOrganizacion(curso, 10);
		UUID a = id(intentar(curso.alumno(), desafio));
		assertThat(notas.vidas(curso)).isEqualTo("4 0");

		GradeCorrector.Correction baja = notas.corregir(curso, a, "20");

		assertThat(baja.coinsMoved()).isZero();
		assertThat(baja.xpMoved()).isZero();
		assertThat(baja.livesMoved()).isEqualTo(-1);
		assertThat(notas.intento(a)).containsEntry("life_recovered", false);
		assertThat(notas.corregir(curso, a, "80").livesMoved()).isEqualTo(1);
		assertThat(notas.intento(a)).containsEntry("life_recovered", true).containsEntry("xp_awarded", 0);
		assertThat(notas.vidas(curso)).isEqualTo("4 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Sin una vida libre no se le saca: queda desaprobado y con la vida anotada como devuelta. */
	@Test
	void el_de_recuperacion_sin_vida_libre_para_sacar_queda_con_la_que_dio() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 80);
		programados.add(desafio);
		condicion.programar(desafio, OpeningDecision.allowRecovery());
		vidasDeLaOrganizacion(curso, 10);
		UUID a = id(intentar(curso.alumno(), desafio));
		jdbc.update("UPDATE economy_account SET reserved_lives = lives WHERE cohort_id = ?", curso.cohorte().id());

		assertThat(notas.corregir(curso, a, "20").livesMoved()).isZero();

		assertThat(notas.intento(a)).containsEntry("passed", false).containsEntry("life_recovered", true);
	}

	/** Criterio 12: los datos. */
	@Test
	void motivo_y_nota_fuera_de_rango_son_400() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));

		for (GradeCorrector.Command mal : List.of(con("80", ""), con("80", "   "), con("80", "x".repeat(501)),
				con("-1", "motivo"), con("100.01", "motivo"), con("80.001", "motivo"),
				new GradeCorrector.Command(null, 0, new BigDecimal("80"), "motivo"),
				new GradeCorrector.Command(UUID.randomUUID(), 0, null, "motivo"))) {
			rechaza(() -> notas.corregir(curso, docente(curso), a, mal), ProblemType.VALIDATION_ERROR);
		}
		assertThat(notas.revisiones(a)).isZero();
		// El tope justo entra entero, contado en caracteres y no en unidades de Java.
		String largo = "😀".repeat(500);
		notas.corregir(curso, docente(curso), a, con("80", "  " + largo + "  "));
		assertThat(jdbc.queryForObject("SELECT reason FROM challenges_grade_revision WHERE attempt_id = ?", String.class,
				a)).isEqualTo(largo);
	}

	/** Criterio 12: el estado del intento. */
	@Test
	void la_misma_nota_un_abierto_en_correccion_o_cancelado_son_409() {
		Desafios.Curso curso = curso();
		UUID desafio = desafio(curso, 70);
		UUID a = id(intentar(curso.alumno(), desafio));
		rechaza(() -> notas.corregir(curso, a, "70.00"), ProblemType.CONFLICT);

		UUID otro = desafio(curso, 70);
		UUID abierto = Desafios.id(abrir(curso.alumno(), otro).expectStatus().isCreated());
		rechaza(() -> notas.corregir(curso, abierto, "80"), ProblemType.CONFLICT);
		contenido.programar(otro).notaPendiente();
		entregar(curso.alumno(), abierto).expectStatus().isOk();
		rechaza(() -> notas.corregir(curso, abierto, "80"), ProblemType.CONFLICT);
		jdbc.update("UPDATE challenges_attempt SET status = 'CANCELLED', closed_at = now(), closed_by = 'STUDENT',"
				+ " grading_requested_at = NULL, grading_requested_by = NULL WHERE id = ?", abierto);
		rechaza(() -> notas.corregir(curso, abierto, "80"), ProblemType.CONFLICT);
		jdbc.update("UPDATE challenges_attempt SET revision = 50 WHERE id = ?", a);
		rechaza(() -> notas.corregir(curso, a, "80"), ProblemType.CONFLICT);
	}

	/** Criterio 13. */
	@Test
	void con_el_alumno_retirado_o_la_cohorte_archivada_es_409_y_no_cambia_nada() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));
		Desafios.retirar(curso.docente(), curso.inscripcion());
		rechaza(() -> notas.corregir(curso, a, "40"), ProblemType.CONFLICT);
		assertThat(notas.intento(a)).containsEntry("score", "70.00").containsEntry("revision", 0);

		Desafios.Curso archivado = curso();
		UUID b = id(intentar(archivado.alumno(), desafio(archivado, 70)));
		Desafios.archivarCohorte(archivado.docente(), archivado.cohorte(), archivado.inscripcion()).expectStatus().isOk();
		rechaza(() -> notas.corregir(archivado, b, "40"), ProblemType.CONFLICT);
		assertThat(notas.intento(b)).containsEntry("score", "70.00").containsEntry("revision", 0);
		assertThat(notas.revisiones(a) + notas.revisiones(b)).isZero();
	}

	@Test
	void con_la_cuenta_cerrada_de_quien_cursa_la_reabre_y_sigue() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));
		jdbc.update("UPDATE economy_account SET status = 'UNENROLLED', closed_at = now() WHERE cohort_id = ?",
				curso.cohorte().id());

		assertThat(notas.corregir(curso, a, "40").coinsMoved()).isEqualByComparingTo("-100");

		assertThat(jdbc.queryForObject("SELECT status FROM economy_account WHERE cohort_id = ?", String.class,
				curso.cohorte().id())).isEqualTo("OPEN");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterios 18 y 19, uno detrás del otro. */
	@Test
	void repetir_contesta_lo_mismo_y_partir_de_una_revision_vieja_es_409_con_la_actual() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));
		GradeCorrector.Command primero = pedido(0, "40");
		GradeCorrector.Correction hecho = notas.corregir(curso, docente(curso), a, primero);

		assertThat(notas.corregir(curso, docente(curso), a, primero)).usingRecursiveComparison()
				.withComparatorForType(BigDecimal::compareTo, BigDecimal.class).isEqualTo(hecho);
		assertThat(notas.revisiones(a)).isEqualTo(1);
		assertThat(eventos.stream(AttemptCorrected.class).filter(e -> e.attemptId().equals(a))).hasSize(1);
		rechaza(() -> notas.corregir(curso, docente(curso), a,
				new GradeCorrector.Command(primero.id(), 0, new BigDecimal("40"), "otro motivo")), ProblemType.CONFLICT);
		rechaza(() -> notas.corregir(curso, docente(curso), a,
				new GradeCorrector.Command(primero.id(), 0, new BigDecimal("41"), primero.reason())), ProblemType.CONFLICT);

		assertThatThrownBy(() -> notas.corregir(curso, docente(curso), a, pedido(0, "90")))
				.isInstanceOfSatisfying(ProblemException.class, e -> {
					assertThat(e.type()).isEqualTo(ProblemType.CONFLICT);
					assertThat(e.properties()).containsEntry("revision", 1);
				});
		// El mismo identificador en otro intento es otro contenido.
		UUID b = id(intentar(curso.alumno(), desafio(curso, 70)));
		rechaza(() -> notas.corregir(curso, docente(curso), b, primero), ProblemType.CONFLICT);
		// Repetido contesta también con el alumno ya retirado.
		Desafios.retirar(curso.docente(), curso.inscripcion());
		assertThat(notas.corregir(curso, docente(curso), a, primero).revision()).isEqualTo(1);
	}

	@Test
	void corrige_el_personal_con_papel_de_escritura_y_nadie_mas() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), desafio(curso, 70)));
		Set<String> delDocente = Set.of("challenges.results.read", "challenges.results.correct");
		Desafios escuela = new Desafios(accounts, http);
		UUID lector = escuela.cuenta(curso.escuela(), Role.PROFESSOR, "Lector").id();
		Desafios.asignar(curso.docente(), curso.cohorte(), lector, "PROFESSOR_READ_ONLY");
		UUID ajeno = escuela.cuenta(curso.escuela(), Role.PROFESSOR, "Ajeno").id();
		AuthenticatedUser administrador = persona(curso, curso.escuela().user(Role.ADMIN).id(), "ADMIN",
				Set.of("challenges.challenges.manage-all", "challenges.results.read"));

		rechaza(() -> notas.corregir(curso, persona(curso, lector, "PROFESSOR", delDocente), a, pedido(0, "40")),
				ProblemType.FORBIDDEN);
		rechaza(() -> notas.corregir(curso, administrador, a, pedido(0, "40")), ProblemType.FORBIDDEN);
		rechaza(() -> notas.corregir(curso, persona(curso, ajeno, "PROFESSOR", delDocente), a, pedido(0, "40")),
				ProblemType.NOT_FOUND);
		rechaza(() -> notas.corregir(curso,
				persona(curso, curso.alumnoId(), "STUDENT", Set.of("challenges.attempts.self")), a, pedido(0, "40")),
				ProblemType.NOT_FOUND);
		Desafios.Curso otraEscuela = curso();
		rechaza(() -> notas.corregir(otraEscuela, a, "40"), ProblemType.NOT_FOUND);
		assertThat(notas.revisiones(a)).isZero();
	}

	/** El nodo que depende del desafío se cierra al desaprobarlo y se abre al aprobarlo: el camino se calcula al leer. */
	@Test
	void el_nodo_siguiente_se_cierra_y_se_abre_con_la_correccion() {
		Desafios.Curso curso = curso();
		UUID primero = desafio(curso, 70);
		UUID segundo = desafio(curso, 70);
		UUID seccion = Desafios.id(Desafios.post(curso.docente(), "/api/v1/roadmap/cohorts/{id}/roadmap/sections",
				Map.of("name", "Unidad 1", "position", 0), curso.cohorte().id()).expectStatus().isCreated());
		UUID nodoA = nodo(curso, seccion, primero, 0);
		UUID nodoB = nodo(curso, seccion, segundo, 1);
		Desafios.put(curso.docente(), "/api/v1/roadmap/nodes/{id}", Map.of("sectionId", seccion, "title", "Nodo B", "position", 1,
				"rule", Map.of("op", "AND", "operands", List.of(Map.of("node", nodoA.toString())))), nodoB)
				.expectStatus().isOk();
		UUID a = id(intentar(curso.alumno(), primero));
		notas.corregir(curso, a, "40");

		assertThat(body(abrir(curso.alumno(), segundo).expectStatus().isEqualTo(409)))
				.containsEntry("reason", "RULE_NOT_MET");
		notas.corregir(curso, a, "70");

		abrir(curso.alumno(), segundo).expectStatus().isCreated();
	}

	private UUID nodo(Desafios.Curso curso, UUID seccion, UUID desafio, int posicion) {
		return Desafios.id(Desafios.post(curso.docente(), "/api/v1/roadmap/sections/{id}/nodes",
				Map.of("type", "CHALLENGE", "challengeId", desafio, "title", "Nodo", "position", posicion), seccion)
				.expectStatus().isCreated());
	}

	private Desafios.Curso curso() {
		return Desafios.curso(organizations.create());
	}

	/** Publicado, con premio de 100 monedas y 250 de XP, umbral 60 y sin reintentos; esas notas, en orden. */
	private UUID desafio(Desafios.Curso curso, double... calificaciones) {
		return publicado(curso, contenido, Map.of("coins", 100, "xp", 250), calificaciones);
	}

	private static GradeCorrector.Command con(String nota, String motivo) {
		return new GradeCorrector.Command(UUID.randomUUID(), 0, new BigDecimal(nota), motivo);
	}

	private static void rechaza(ThrowingCallable pedido, ProblemKind tipo) {
		assertThatThrownBy(pedido).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(tipo));
	}

	private void gastar(Desafios.Curso curso, String monto) {
		TenantScope.run(curso.escuela().id(), () -> transaction.executeWithoutResult(tx -> ledger.charge(new Charge(
				curso.cohorte().id(), curso.alumnoId(), new BigDecimal(monto), ChargeKind.PURCHASE, UUID.randomUUID(),
				"compra"))));
	}

	/** {@code PAR-12}: las iniciales no cambian lo que ya tiene; el máximo, sí lo que entra. */
	private void vidasDeLaOrganizacion(Desafios.Curso curso, int maximo) {
		Desafios.parametro(curso.escuela(), "PAR-12", Map.of("initial_lives", Math.min(3, maximo), "max_lives", maximo));
	}

	/** Deja el saldo a {@code lugar} monedas del máximo, con un asiento puesto desde el test. */
	private void llenarHastaDejarLugarPara(Desafios.Curso curso, String lugar, String actual) {
		String monto = new BigDecimal("9999999999.99").subtract(new BigDecimal(lugar))
				.subtract(new BigDecimal(actual)).toPlainString();
		jdbc.update("""
				INSERT INTO economy_coin_entry (id, organization_id, account_id, type, amount, balance_after, reference_id,
				    created_at)
				SELECT gen_random_uuid(), organization_id, id, 'MANUAL_GRANT_CREDIT', CAST(? AS numeric),
				    balance + CAST(? AS numeric), gen_random_uuid(), clock_timestamp()
				FROM economy_account WHERE cohort_id = ?""", monto, monto, curso.cohorte().id());
		jdbc.update("UPDATE economy_account SET balance = balance + CAST(? AS numeric) WHERE cohort_id = ?", monto,
				curso.cohorte().id());
	}
}
