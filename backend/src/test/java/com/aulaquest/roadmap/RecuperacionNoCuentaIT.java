package com.aulaquest.roadmap;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static com.aulaquest.roadmap.Camino.crearNodo;
import static com.aulaquest.roadmap.Camino.mio;
import static com.aulaquest.roadmap.Camino.nodos;
import static com.aulaquest.roadmap.Camino.seccion;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La recuperación no cuenta para el resultado del desafío, y lo que ya estaba aprobado gracias a ella se conserva
 * ({@code PLAN.md} §11 n.º 835). El "viejo" se arma dejando la fila como la dejaba el código anterior.
 */
@IntegrationTest
class RecuperacionNoCuentaIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final JdbcTemplate jdbc;

	@Autowired
	RecuperacionNoCuentaIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.jdbc = jdbc;
	}

	@Test
	void aprobar_solo_la_recuperacion_no_aprueba_el_desafio_en_results_camino_ni_reporting() {
		Escenario e = escenario(0, 100);
		perderLaVida(e);
		Object saldo = vidas(e).get("balance");

		intentar(e.curso().alumno(), e.recuperacion());
		assertThat(resultado(e)).containsEntry("status", "IN_PROGRESS").containsEntry("countedScore", null);
		assertThat(reporte(e)).containsEntry("challenges_passed", 0).containsEntry("challenges_failed", 1);
		Map<String, Object> aprobado = intentar(e.curso().alumno(), e.recuperacion());

		// La vida vuelve igual, sin monedas ni XP.
		assertThat(aprobado).containsEntry("lifeRecovered", true).containsEntry("coinsAwarded", 0)
				.containsEntry("xpAwarded", 0);
		assertThat(vidas(e)).containsEntry("lives", 1).containsEntry("balance", saldo);
		assertThat(resultado(e)).containsEntry("status", "IN_PROGRESS").containsEntry("countedScore", null);
		assertThat(reporte(e)).containsEntry("challenges_passed", 0).containsEntry("challenges_failed", 1);
		aNormal(e);
		assertThat(nodo(e)).containsEntry("state", "AVAILABLE");
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	@Test
	void corregir_la_recuperacion_de_un_alumno_nuevo_tampoco_lo_aprueba() {
		Escenario e = escenario(0);
		perderLaVida(e);
		UUID intento = uuid(intentar(e.curso().alumno(), e.recuperacion()));

		assertThat(corregir(e, intento, 100)).containsEntry("resultStatus", "IN_PROGRESS").containsEntry("livesMoved", 1);

		assertThat(resultado(e)).containsEntry("status", "IN_PROGRESS");
		assertThat(vidas(e)).containsEntry("lives", 1);
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	@Test
	void el_ya_aprobado_vuelve_a_rendir_y_lo_conserva_y_su_primer_normal_cobra() {
		Escenario e = escenario(100, 0);
		perderLaVida(e);
		viejo(e, uuid(intentar(e.curso().alumno(), e.recuperacion())));
		Timestamp fecha = fecha(e);
		intentar(e.curso().alumno(), e.pierde());

		assertThat(intentar(e.curso().alumno(), e.recuperacion())).containsEntry("passed", false);

		assertThat(resultado(e)).containsEntry("status", "PASSED").containsEntry("countedScore", 100.0);
		assertThat(fecha(e)).isEqualTo(fecha);
		assertThat(reporte(e)).containsEntry("challenges_passed", 1);
		aNormal(e);
		assertThat(nodo(e)).containsEntry("state", "PASSED");
		contenido.programar(e.recuperacion()).notaFija(90);
		Map<String, Object> normal = intentar(e.curso().alumno(), e.recuperacion());
		assertThat(normal).containsEntry("attemptKind", "NORMAL");
		assertThat(((Number) normal.get("coinsAwarded")).intValue()).isPositive();
		assertThat(((Number) normal.get("xpAwarded")).intValue()).isPositive();
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	@Test
	void el_ya_aprobado_lo_conserva_al_corregir_y_la_vida_se_mueve_igual() {
		Escenario e = escenario(100);
		perderLaVida(e);
		UUID intento = uuid(intentar(e.curso().alumno(), e.recuperacion()));
		viejo(e, intento);
		Timestamp fecha = fecha(e);
		Object saldo = vidas(e).get("balance");

		assertThat(corregir(e, intento, 0)).containsEntry("resultStatus", "PASSED").containsEntry("livesMoved", -1)
				.containsEntry("xpMoved", 0);

		assertThat(resultado(e)).containsEntry("status", "PASSED").containsEntry("countedScore", 0.0);
		assertThat(fecha(e)).isEqualTo(fecha);
		assertThat(vidas(e)).containsEntry("lives", 0).containsEntry("balance", saldo);
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	@Test
	void el_ya_aprobado_lo_conserva_al_anular() {
		Escenario e = escenario(100);
		perderLaVida(e);
		UUID intento = uuid(intentar(e.curso().alumno(), e.recuperacion()));
		viejo(e, intento);
		Timestamp fecha = fecha(e);
		Object saldo = vidas(e).get("balance");

		assertThat(anular(e, intento)).containsEntry("resultStatus", "PASSED").containsEntry("livesMoved", -1);

		assertThat(resultado(e)).containsEntry("status", "PASSED").containsEntry("countedScore", null);
		assertThat(fecha(e)).isEqualTo(fecha);
		assertThat(reporte(e)).containsEntry("challenges_passed", 1);
		assertThat(vidas(e)).containsEntry("lives", 0).containsEntry("balance", saldo);
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	/** Aprobó la recuperación y después un normal: corregir el normal no le saca lo que la recuperación ya le dio. */
	@Test
	void con_un_normal_aprobado_despues_tambien_lo_conserva() {
		Escenario e = escenario(100);
		perderLaVida(e);
		viejo(e, uuid(intentar(e.curso().alumno(), e.recuperacion())));
		aNormal(e);
		UUID normal = uuid(intentar(e.curso().alumno(), e.recuperacion()));

		assertThat(corregir(e, normal, 0)).containsEntry("resultStatus", "PASSED");
	}

	/**
	 * La fecha conservada no pasa a la del normal aunque la recuperación deje de estar aprobada: con ella se lo sigue
	 * reconociendo cuando después se corrige el normal.
	 */
	@Test
	void la_fecha_conservada_no_se_mueve_y_no_pierde_el_aprobado_al_corregir_los_dos() {
		Escenario e = escenario(100);
		perderLaVida(e);
		UUID recuperacion = uuid(intentar(e.curso().alumno(), e.recuperacion()));
		viejo(e, recuperacion);
		Timestamp fecha = fecha(e);
		aNormal(e);
		UUID normal = uuid(intentar(e.curso().alumno(), e.recuperacion()));

		assertThat(corregir(e, recuperacion, 0)).containsEntry("resultStatus", "PASSED");
		assertThat(fecha(e)).isEqualTo(fecha);
		assertThat(corregir(e, normal, 0)).containsEntry("resultStatus", "PASSED");

		assertThat(resultado(e)).containsEntry("status", "PASSED");
		assertThat(fecha(e)).isEqualTo(fecha);
	}

	/** La fecha de un aprobado viejo puede no ser la de un cierre: se lo reconoce porque no hay un normal aprobado. */
	@Test
	void el_aprobado_por_una_correccion_vieja_tambien_se_conserva() {
		Escenario e = escenario(100);
		perderLaVida(e);
		UUID intento = uuid(intentar(e.curso().alumno(), e.recuperacion()));
		viejo(e, intento);
		jdbc.update("UPDATE challenges_result SET first_passed_at = now() WHERE challenge_id = ?", e.recuperacion());

		assertThat(corregir(e, intento, 0)).containsEntry("resultStatus", "PASSED");
	}

	// --- Armado ---

	private Escenario escenario(double... notasDeLaRecuperacion) {
		TestOrganization escuela = organizations.create();
		Desafios.parametro(escuela, "PAR-12", Map.of("initial_lives", 1, "max_lives", 3));
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID pierde = publicado(curso, contenido, Map.of());
		contenido.programar(pierde).notaFija(0);
		UUID recuperacion = publicado(curso, contenido, Map.of("coins", 50), notasDeLaRecuperacion);
		UUID s = seccion(curso.docente(), cohorte, "Unidad 1");
		UUID nodo = Desafios.id(crearNodo(curso.docente(), s, Map.of("type", "CHALLENGE", "livesPolicy", "RECOVERY",
				"challengeId", recuperacion)).expectStatus().isCreated());
		return new Escenario(curso, cohorte, pierde, recuperacion, s, nodo);
	}

	private record Escenario(Desafios.Curso curso, UUID cohorte, UUID pierde, UUID recuperacion, UUID seccion,
			UUID nodo) {
	}

	private void perderLaVida(Escenario e) {
		intentar(e.curso().alumno(), e.pierde());
		intentar(e.curso().alumno(), e.pierde());
		assertThat(vidas(e)).containsEntry("lives", 0);
	}

	/** Como quedaba cuando la recuperación contaba: aprobado, con su nota y la fecha de su cierre. */
	private void viejo(Escenario e, UUID intento) {
		assertThat(jdbc.update("UPDATE challenges_result r SET status = 'PASSED', counted_attempt_id = a.id,"
				+ " counted_score = a.score, first_passed_at = a.closed_at FROM challenges_attempt a"
				+ " WHERE a.id = ? AND r.challenge_id = a.challenge_id AND r.student_id = a.student_id", intento))
				.isEqualTo(1);
	}

	private void aNormal(Escenario e) {
		Camino.reemplazarNodo(e.curso().docente(), e.nodo(), Map.of("sectionId", e.seccion(), "type", "CHALLENGE",
				"challengeId", e.recuperacion(), "livesPolicy", "STANDARD")).expectStatus().isOk();
	}

	private Map<String, Object> nodo(Escenario e) {
		return nodos(body(mio(e.curso().alumno(), e.cohorte()).expectStatus().isOk())).get(e.nodo().toString());
	}

	private Map<String, Object> resultado(Escenario e) {
		return Desafios.list(Desafios.get(e.curso().alumno(), Desafios.BASE + "/cohorts/{id}/results/me", e.cohorte())
				.expectStatus().isOk()).stream()
				.filter(r -> r.get("challengeId").equals(e.recuperacion().toString())).findFirst().orElseThrow();
	}

	private Map<String, Object> reporte(Escenario e) {
		return jdbc.queryForMap("SELECT challenges_passed, challenges_failed FROM reporting_student_activity"
				+ " WHERE cohort_id = ?", e.cohorte());
	}

	private Timestamp fecha(Escenario e) {
		return jdbc.queryForObject("SELECT first_passed_at FROM challenges_result WHERE challenge_id = ?",
				Timestamp.class, e.recuperacion());
	}

	private Map<String, Object> vidas(Escenario e) {
		return cuenta(jdbc, e.cohorte(), e.curso().alumnoId());
	}

	private static Map<String, Object> corregir(Escenario e, UUID intento, int nota) {
		return body(Desafios.post(e.curso().docente(), Desafios.BASE + "/attempts/{id}/corrections",
				Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "score", nota, "reason", "x"), intento)
				.expectStatus().isOk());
	}

	private static Map<String, Object> anular(Escenario e, UUID intento) {
		return body(Desafios.post(e.curso().docente(), Desafios.BASE + "/attempts/{id}/annulment",
				Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "reason", "x"), intento).expectStatus().isOk());
	}

	private static UUID uuid(Map<String, Object> intento) {
		return UUID.fromString((String) intento.get("id"));
	}
}
