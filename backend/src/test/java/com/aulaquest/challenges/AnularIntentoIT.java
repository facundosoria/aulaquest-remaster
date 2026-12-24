package com.aulaquest.challenges;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.ChallengeResults;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.economy.spi.Charge;
import com.aulaquest.economy.spi.ChargeKind;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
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
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/** Anular un intento corregido ({@code challenges-notas/spec.md}, criterios 14 a 19). */
@IntegrationTest
@RecordApplicationEvents
class AnularIntentoIT {

	private static final String ANULACION = Desafios.BASE + "/attempts/{id}/annulment";
	private static final String RESULTADO = "SELECT id FROM challenges_result WHERE challenge_id = ? FOR UPDATE";

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido teorico;
	private final ContenidoPractico practico;
	private final GradeCorrector corrector;
	private final AttemptDirectory directorio;
	private final ChallengeResults resultados;
	private final EconomyLedger ledger;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final Correccion correccion;
	private final Correcciones notas;

	@Autowired
	private ApplicationEvents eventos;

	@Autowired
	AnularIntentoIT(TestOrganizations organizations, DesafiosIT.Contenido teorico, ContenidoPractico practico,
			GradeCorrector corrector, AttemptDirectory directorio, ChallengeResults resultados, AttemptCompletion completion,
			AttemptLocks locks, EconomyLedger ledger, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.teorico = teorico;
		this.practico = practico;
		this.corrector = corrector;
		this.directorio = directorio;
		this.resultados = resultados;
		this.ledger = ledger;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.correccion = new Correccion(completion, locks, directorio, transactions, jdbc);
		this.notas = new Correcciones(corrector, jdbc, transactions);
	}

	/** Criterio 14. */
	@Test
	void anular_el_unico_aprobado_lo_saca_de_la_cuenta_y_deja_abrir_otro_gratis() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100, "xp", 250), 70, 70);
		UUID a = id(intentar(curso.alumno(), desafio));
		gastar(curso, "70");

		GradeCorrector.Correction hecho = anular(curso, a);

		assertThat(hecho.coinsMoved()).isEqualByComparingTo("-30");
		assertThat(hecho.coinsNotRecovered()).isEqualByComparingTo("70");
		assertThat(hecho.xpMoved()).isEqualTo(-175);
		assertThat(hecho.after().passed()).isFalse();
		assertThat(notas.intento(a)).containsEntry("xp_awarded", 0).containsEntry("coins_awarded", 70)
				.containsEntry("unrecovered", "70.00");
		assertThat(notas.resultado(desafio)).containsEntry("status", "IN_PROGRESS").containsEntry("score", null)
				.containsEntry("counted_attempt_id", null).containsEntry("first_passed_at", null);
		assertThat(usados(desafio)).isZero();
		assertThat(calificados(curso)).isZero();
		assertThat(enElDirectorio(curso, a)).isFalse();
		assertThat(eventos.stream(AttemptCorrected.class).filter(e -> e.attemptId().equals(a))).singleElement()
				.satisfies(e -> assertThat(e.annulled()).isTrue());

		Map<String, Object> otro = intentar(curso.alumno(), desafio);

		// Gratis, y paga menos lo que no se le pudo sacar al anulado.
		assertThat(otro).containsEntry("lifeAtStake", false).containsEntry("coinsAwarded", 30)
				.containsEntry("number", 2);
		assertThat(usados(desafio)).isEqualTo(1);
		assertThat(calificados(curso)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 15. */
	@Test
	void anular_uno_que_habia_perdido_una_vida_la_devuelve_y_no_toca_monedas() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of(), 10, 20);
		intentar(curso.alumno(), desafio);
		UUID b = id(intentar(curso.alumno(), desafio));
		assertThat(notas.vidas(curso)).isEqualTo("2 0");

		GradeCorrector.Correction hecho = anular(curso, b);

		assertThat(hecho.livesMoved()).isEqualTo(1);
		assertThat(hecho.coinsMoved()).isZero();
		assertThat(notas.vidas(curso)).isEqualTo("3 0");
		assertThat(notas.intento(b)).containsEntry("life_lost", false);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Un desaprobado con monedas sin recuperar: anularlo no cambia el veredicto, así que no se le saca más. */
	@Test
	void anular_un_desaprobado_no_cobra_lo_que_habia_quedado_sin_recuperar() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100), 70);
		UUID a = id(intentar(curso.alumno(), desafio));
		gastar(curso, "100");
		notas.corregir(curso, a, "40");
		UUID otro = publicado(curso, teorico, Map.of("coins", 50), 70);
		intentar(curso.alumno(), otro);

		GradeCorrector.Correction hecho = anular(curso, a);

		assertThat(hecho.coinsMoved()).isZero();
		assertThat(hecho.coinsNotRecovered()).isEqualByComparingTo("100");
		assertThat(notas.saldo(curso)).isEqualTo("50.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** La tabla de la spec: el que aprobó con una vida en juego la pierde al anularlo. */
	@Test
	void anular_un_aprobado_que_habia_puesto_una_vida_en_juego_la_pierde() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of(), 10, 90);
		intentar(curso.alumno(), desafio);
		UUID b = id(intentar(curso.alumno(), desafio));

		assertThat(anular(curso, b).livesMoved()).isEqualTo(-1);

		assertThat(notas.vidas(curso)).isEqualTo("2 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 15: aprobado al corregir sin lugar para devolver la vida; al anularlo, con lugar, vuelve. */
	@Test
	void anular_un_aprobado_que_seguia_con_la_vida_perdida_la_devuelve() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100), 10, 20);
		// El primero es gratis; el segundo pone la vida en juego y la pierde.
		intentar(curso.alumno(), desafio);
		UUID a = id(intentar(curso.alumno(), desafio));
		Desafios.parametro(curso.escuela(), "PAR-12", Map.of("initial_lives", 2, "max_lives", 2));
		assertThat(notas.corregir(curso, a, "90").livesMoved()).isZero();
		assertThat(notas.intento(a)).containsEntry("passed", true).containsEntry("life_lost", true);
		Desafios.parametro(curso.escuela(), "PAR-12", Map.of("initial_lives", 3, "max_lives", 10));

		GradeCorrector.Correction hecho = anular(curso, a);

		assertThat(hecho.livesMoved()).isEqualTo(1);
		assertThat(hecho.coinsMoved()).isEqualByComparingTo("-100");
		assertThat(notas.intento(a)).containsEntry("life_lost", false);
		assertThat(notas.vidas(curso)).isEqualTo("3 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El anulado no es "ya aprobó": otro que pasa a aprobar paga. */
	@Test
	void despues_de_anular_el_aprobado_corregir_otro_a_aprobado_paga() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100, "xp", 250), 90, 10);
		UUID a = id(intentar(curso.alumno(), desafio));
		UUID b = id(intentar(curso.alumno(), desafio));
		anular(curso, a);

		GradeCorrector.Correction hecho = notas.corregir(curso, b, "90");

		assertThat(hecho.otherPassedAttempt()).isFalse();
		assertThat(hecho.coinsMoved()).isEqualByComparingTo("100");
		assertThat(hecho.xpMoved()).isPositive();
	}

	/** El cierre no cuenta el anulado: un desaprobado después no queda aprobado. */
	@Test
	void despues_de_anular_el_unico_aprobado_un_desaprobado_no_deja_el_desafio_aprobado() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of(), 90, 10);
		anular(curso, id(intentar(curso.alumno(), desafio)));

		intentar(curso.alumno(), desafio);

		assertThat((String) notas.resultado(desafio).get("status")).isNotEqualTo("PASSED");
		assertThat(notas.resultado(desafio).get("first_passed_at")).isNull();
	}

	@Test
	void el_alumno_recupera_el_intento_gratis_del_anulado() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of(), 10);
		Object antes = gratis(curso, desafio);
		UUID a = id(intentar(curso.alumno(), desafio));
		assertThat(gratis(curso, desafio)).isNotEqualTo(antes);

		anular(curso, a);

		assertThat(gratis(curso, desafio)).isEqualTo(antes);
	}

	private static Object gratis(Desafios.Curso curso, UUID desafio) {
		return body(Desafios.get(curso.alumno(), Desafios.BASE + "/challenges/{id}", desafio).expectStatus().isOk())
				.get("freeAttemptsLeft");
	}

	@Test
	void anular_uno_de_recuperacion_saca_la_vida_que_dio() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of(), 90, 90);
		intentar(curso.alumno(), desafio);
		UUID b = Desafios.id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		jdbc.update("UPDATE challenges_attempt SET kind = 'RECOVERY', life_at_stake = false, reward_coins = 0,"
				+ " reward_xp_max = 0 WHERE id = ?", b);
		Desafios.parametro(curso.escuela(), "PAR-12", Map.of("initial_lives", 3, "max_lives", 10));
		assertThat(body(entregar(curso.alumno(), b).expectStatus().isOk())).containsEntry("lifeRecovered", true);

		GradeCorrector.Correction hecho = anular(curso, b);

		assertThat(hecho.livesMoved()).isEqualTo(-1);
		assertThat(notas.intento(b)).containsEntry("life_recovered", false);
		assertThat(notas.vidas(curso)).isEqualTo("3 0");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 16. */
	@Test
	void anular_el_que_pago_deja_aprobado_con_la_nota_y_la_fecha_del_otro() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100), 80, 70);
		UUID pago = id(intentar(curso.alumno(), desafio));
		UUID otro = id(intentar(curso.alumno(), desafio));

		GradeCorrector.Correction hecho = anular(curso, pago);

		assertThat(hecho.otherPassedAttempt()).isTrue();
		assertThat(hecho.coinsMoved()).isEqualByComparingTo("-100");
		assertThat(hecho.resultStatus().name()).isEqualTo("PASSED");
		assertThat(notas.resultado(desafio)).containsEntry("score", "70.00").containsEntry("counted_attempt_id", otro);
		assertThat(notas.resultado(desafio).get("first_passed_at")).isEqualTo(jdbc.queryForObject(
				"SELECT closed_at FROM challenges_attempt WHERE id = ?", java.sql.Timestamp.class, otro));
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Con un intento abierto, el anulado ya no es "el desafío aprobado". */
	@Test
	void el_abierto_que_cierra_despues_de_anular_el_aprobado_paga() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100), 80, 90);
		UUID a = id(intentar(curso.alumno(), desafio));
		UUID abierto = Desafios.id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		anular(curso, a);

		assertThat(body(entregar(curso.alumno(), abierto).expectStatus().isOk())).containsEntry("coinsAwarded", 100);

		assertThat(notas.resultado(desafio)).containsEntry("status", "PASSED").containsEntry("score", "90.00");
		assertThat(usados(desafio)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 17, y la vista previa. */
	@Test
	void se_sigue_viendo_con_su_motivo_y_no_se_corrige_ni_se_anula_otra_vez() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100), 70);
		UUID a = id(intentar(curso.alumno(), desafio));
		Map<String, Object> pedido = Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "reason", "Se copió");

		Map<String, Object> previa = body(pedir(curso.docente(), a, true, pedido).expectStatus().isOk());
		assertThat(notas.revisiones(a)).isZero();
		assertThat(notas.saldo(curso)).isEqualTo("100.00");

		assertThat(body(pedir(curso.docente(), a, false, pedido).expectStatus().isOk())).isEqualTo(previa);
		assertThat(body(pedir(curso.docente(), a, false, pedido).expectStatus().isOk())).isEqualTo(previa);

		assertThat(body(Desafios.get(curso.alumno(), Desafios.BASE + "/attempts/{id}", a).expectStatus().isOk()))
				.containsKey("annulledAt").containsEntry("score", 70.0);
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> historial = Desafios.get(curso.alumno(), Desafios.BASE + "/attempts/{id}/revisions", a)
				.expectStatus().isOk().returnResult(List.class).getResponseBody();
		assertThat(historial).singleElement().satisfies(r -> assertThat(r).containsEntry("kind", "ANNULMENT")
				.containsEntry("reason", "Se copió"));
		pedir(curso.docente(), a, false, Map.of("id", pedido.get("id"), "expectedRevision", 0, "reason", "Otro motivo"))
				.expectStatus().isEqualTo(409);
		pedir(curso.docente(), a, false, Map.of("id", UUID.randomUUID(), "expectedRevision", 1, "reason", "x"))
				.expectStatus().isEqualTo(409);
		Desafios.post(curso.docente(), Desafios.BASE + "/attempts/{id}/corrections",
				Map.of("id", UUID.randomUUID(), "expectedRevision", 1, "score", 10, "reason", "x"), a)
				.expectStatus().isEqualTo(409);
		assertThat(notas.revisiones(a)).isEqualTo(1);
		assertThat(notas.ajustes(a)).isEqualTo(1);
	}

	@Test
	void un_preview_mal_escrito_es_400_y_no_anula() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), publicado(curso, teorico, Map.of("coins", 100), 70)));
		Map<String, Object> pedido = Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "reason", "x");

		for (String consulta : List.of("?preview", "?preview=", "?preview=quizas", "?preview=true&preview=false")) {
			Desafios.post(curso.docente(), ANULACION + consulta, pedido, a).expectStatus().isBadRequest();
		}

		assertThat(notas.revisiones(a)).isZero();
		assertThat(notas.ajustes(a)).isZero();
		assertThat(notas.saldo(curso)).isEqualTo("100.00");
	}

	@Test
	void anula_el_docente_de_la_cohorte_con_motivo_y_con_el_alumno_cursando() {
		Desafios.Curso curso = curso();
		UUID a = id(intentar(curso.alumno(), publicado(curso, teorico, Map.of(), 70)));
		Map<String, Object> pedido = Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "reason", "x");

		for (boolean previa : List.of(true, false)) {
			pedir(curso.alumno(), a, previa, pedido).expectStatus().isForbidden();
			pedir(curso.escuela().as(com.aulaquest.identity.domain.Role.ADMIN), a, previa, pedido).expectStatus()
					.isForbidden();
			pedir(curso.docente(), a, previa, Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "reason", " "))
					.expectStatus().isBadRequest();
		}
		Desafios.retirar(curso.docente(), curso.inscripcion());
		pedir(curso.docente(), a, false, pedido).expectStatus().isEqualTo(409);
		assertThat(notas.revisiones(a)).isZero();
	}

	/** Criterios 18 y 19. */
	@Test
	void el_mismo_pedido_dos_veces_a_la_vez_anula_una_y_de_dos_docentes_gana_uno() throws Exception {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100), 70);
		UUID a = id(intentar(curso.alumno(), desafio));
		GradeCorrector.Command pedido = comando(0);

		List<Object> hechos = notas.enFila(RESULTADO, desafio, () -> anular(curso, a, pedido),
				() -> anular(curso, a, pedido));

		assertThat(hechos.get(1)).usingRecursiveComparison()
				.withComparatorForType(BigDecimal::compareTo, BigDecimal.class).isEqualTo(hechos.get(0));
		assertThat(notas.ajustes(a)).isEqualTo(1);

		UUID otroDesafio = publicado(curso, teorico, Map.of("coins", 100), 70);
		UUID b = id(intentar(curso.alumno(), otroDesafio));
		List<Object> dos = notas.enFila(RESULTADO, otroDesafio, () -> anular(curso, b, comando(0)),
				() -> anular(curso, b, comando(0)));

		assertThat(dos.get(1)).isInstanceOfSatisfying(ProblemException.class, e -> {
			assertThat(e.type()).isEqualTo(ProblemType.CONFLICT);
			assertThat(e.properties()).containsEntry("revision", 1);
		});
		assertThat(notas.ajustes(b)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Con un práctico: la nota automática sigue siendo orientativa y el corrector no lo resucita. */
	@Test
	void anular_un_practico_no_cambia_de_quien_es_la_nota() {
		Desafios.Curso curso = curso();
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of("coins", 100), 100);
		UUID a = Desafios.id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		practico.programar(desafio).notaPendiente();
		entregar(curso.alumno(), a).expectStatus().isOk();
		correccion.completar(curso.escuela().id(), a);

		GradeCorrector.Correction hecho = anular(curso, a);

		assertThat(hecho.after().gradeNotice()).isNotNull();
		assertThat(body(Desafios.get(curso.docente(), Desafios.BASE + "/attempts/{id}", a).expectStatus().isOk()))
				.containsEntry("gradeNotice", "ORIENTATIVE");
		correccion.completar(curso.escuela().id(), a);
		assertThat(notas.intento(a)).containsEntry("revision", 1).containsEntry("xp_awarded", 0);
		assertThat(correccion.asientosDeMonedas(a)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	private Desafios.Curso curso() {
		return Desafios.curso(organizations.create());
	}

	private static GradeCorrector.Command comando(int revision) {
		return new GradeCorrector.Command(UUID.randomUUID(), revision, null, "Se anula");
	}

	private GradeCorrector.Correction anular(Desafios.Curso curso, UUID intento) {
		return anular(curso, intento, comando(notas.revision(intento)));
	}

	private GradeCorrector.Correction anular(Desafios.Curso curso, UUID intento, GradeCorrector.Command pedido) {
		return TenantScope.call(curso.escuela().id(), () -> corrector.annul(docente(curso), intento, pedido));
	}

	private static RestTestClient.ResponseSpec pedir(RestTestClient quien, UUID intento, boolean previa,
			Map<String, Object> pedido) {
		return Desafios.post(quien, ANULACION + (previa ? "?preview=true" : ""), pedido, intento);
	}

	private int usados(UUID desafio) {
		return jdbc.queryForObject("SELECT attempts FROM challenges_result WHERE challenge_id = ?", Integer.class,
				desafio);
	}

	private int calificados(Desafios.Curso curso) {
		return TenantScope.call(curso.escuela().id(),
				() -> resultados.gradedAttempts(curso.cohorte().id(), curso.alumnoId()));
	}

	/** Lo que otro módulo ve como aprobado, y lo que decide si se muestra la clave. */
	private boolean enElDirectorio(Desafios.Curso curso, UUID intento) {
		return TenantScope.call(curso.escuela().id(), () -> directorio.find(intento).orElseThrow().passed()
				|| directorio.correctionVisible(intento));
	}

	private void gastar(Desafios.Curso curso, String monto) {
		TenantScope.run(curso.escuela().id(), () -> transaction.executeWithoutResult(tx -> ledger.charge(new Charge(
				curso.cohorte().id(), curso.alumnoId(), new BigDecimal(monto), ChargeKind.PURCHASE, UUID.randomUUID(),
				"compra"))));
	}
}
