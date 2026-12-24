package com.aulaquest.challenges;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.challenges.spi.event.ChallengeResultChanged;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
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

import static com.aulaquest.challenges.Correcciones.id;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/** {@code POST corrections}, con su vista previa, y {@code GET revisions} ({@code challenges-notas/spec.md}). */
@IntegrationTest
@RecordApplicationEvents
class CorreccionEndpointsIT {

	private static final String CORRECCIONES = Desafios.BASE + "/attempts/{id}/corrections";
	private static final String REVISIONES = Desafios.BASE + "/attempts/{id}/revisions";

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final DesafiosIT.Contenido teorico;
	private final ContenidoPractico practico;
	private final GradeCorrector corrector;
	private final Correcciones notas;

	@Autowired
	private ApplicationEvents eventos;

	@Autowired
	CorreccionEndpointsIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			DesafiosIT.Contenido teorico, ContenidoPractico practico, GradeCorrector corrector, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.teorico = teorico;
		this.practico = practico;
		this.corrector = corrector;
		this.notas = new Correcciones(corrector, jdbc, transactions);
	}

	@Test
	void la_vista_previa_contesta_lo_mismo_que_corregir_y_no_cambia_nada() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100), 50);
		UUID a = id(intentar(curso.alumno(), desafio));
		Map<String, Object> pedido = pedido(0, "70", "Revisé la respuesta");
		Map<String, Object> resultado = notas.resultado(desafio);
		Map<String, Object> intento = notas.intento(a);

		Map<String, Object> previa = body(corregir(curso.docente(), a, true, pedido).expectStatus().isOk());

		assertThat(previa).containsEntry("revision", 1).containsEntry("coinsMoved", 100.0)
				.containsEntry("resultStatus", "PASSED");
		assertThat(notas.intento(a)).isEqualTo(intento);
		assertThat(notas.resultado(desafio)).isEqualTo(resultado);
		assertThat(notas.saldo(curso)).isEqualTo("0.00");
		assertThat(notas.revisiones(a)).isZero();
		assertThat(notas.ajustes(a)).isZero();

		assertThat(body(corregir(curso.docente(), a, false, pedido).expectStatus().isOk())).isEqualTo(previa);
		assertThat(notas.saldo(curso)).isEqualTo("100.00");
		assertThat(notas.revisiones(a)).isEqualTo(1);
	}

	/** Se llama al servicio en este hilo: los eventos de un pedido por HTTP no quedan a la vista del test. */
	@Test
	void la_vista_previa_no_publica_eventos() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID a = id(intentar(curso.alumno(), publicado(curso, teorico, Map.of(), 50)));

		TenantScope.call(curso.escuela().id(),
				() -> corrector.preview(Correcciones.docente(curso), a, Correcciones.pedido(0, "70")));

		assertThat(eventos.stream(AttemptCorrected.class).filter(e -> e.attemptId().equals(a))).isEmpty();
		assertThat(eventos.stream(ChallengeResultChanged.class)
				.filter(e -> e.cohortId().equals(curso.cohorte().id()) && e.previousStatus() != null
						&& e.status().name().equals("PASSED"))).isEmpty();
	}

	@Test
	void la_vista_previa_rechaza_lo_mismo_que_corregir() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID a = id(intentar(curso.alumno(), publicado(curso, teorico, Map.of(), 50)));
		Map<String, Object> sinRevision = Map.of("id", UUID.randomUUID(), "score", 70, "reason", "x");

		for (boolean previa : List.of(true, false)) {
			corregir(curso.docente(), a, previa, sinRevision).expectStatus().isBadRequest();
			corregir(curso.docente(), a, previa, pedido(0, "101", "x")).expectStatus().isBadRequest();
			corregir(curso.docente(), a, previa, pedido(0, "70", " ")).expectStatus().isBadRequest();
			corregir(curso.docente(), a, previa, pedido(0, "70", "x".repeat(501))).expectStatus().isBadRequest();
			corregir(curso.docente(), a, previa, pedido(0, "50", "x")).expectStatus().isEqualTo(409);
			assertThat(body(corregir(curso.docente(), a, previa, pedido(3, "70", "x")).expectStatus().isEqualTo(409)))
					.containsEntry("revision", 0);
		}
		assertThat(notas.revisiones(a)).isZero();
	}

	@Test
	void un_preview_mal_escrito_es_400_y_no_corrige() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, teorico, Map.of("coins", 100), 50);
		UUID a = id(intentar(curso.alumno(), desafio));
		Map<String, Object> pedido = pedido(0, "70", "x");
		Map<String, Object> intento = notas.intento(a);

		for (String consulta : List.of("?preview", "?preview=", "?preview=quizas", "?preview=1", "?preview=TRUE",
				"?preview=true&preview=false", "?preview=false&preview=true", "?preview=true&preview=true")) {
			Desafios.post(curso.docente(), CORRECCIONES + consulta, pedido, a).expectStatus().isBadRequest();
		}

		assertThat(notas.intento(a)).isEqualTo(intento);
		assertThat(notas.saldo(curso)).isEqualTo("0.00");
		assertThat(notas.revisiones(a)).isZero();
		assertThat(notas.ajustes(a)).isZero();

		Desafios.post(curso.docente(), CORRECCIONES + "?preview=false", pedido, a).expectStatus().isOk();
		assertThat(notas.revisiones(a)).isEqualTo(1);
	}

	@Test
	void corrige_el_docente_de_la_cohorte_y_nadie_mas() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID a = id(intentar(curso.alumno(), publicado(curso, teorico, Map.of(), 50)));
		Desafios.Cuenta lector = desafios.cuenta(curso.escuela(), Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		RestTestClient sinPapel = desafios.cuenta(curso.escuela(), Role.PROFESSOR, "Ajeno").client();
		RestTestClient otraEscuela = organizations.create().as(Role.PROFESSOR);

		for (boolean previa : List.of(true, false)) {
			Map<String, Object> pedido = pedido(0, "70", "x");
			corregir(curso.alumno(), a, previa, pedido).expectStatus().isForbidden();
			corregir(curso.escuela().as(Role.ADMIN), a, previa, pedido).expectStatus().isForbidden();
			corregir(lector.client(), a, previa, pedido).expectStatus().isForbidden();
			corregir(sinPapel, a, previa, pedido).expectStatus().isNotFound();
			corregir(otraEscuela, a, previa, pedido).expectStatus().isNotFound();
		}
		assertThat(notas.revisiones(a)).isZero();
	}

	@Test
	void el_historial_va_del_mas_nuevo_al_mas_viejo_y_el_alumno_no_ve_lo_del_personal() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of("coins", 100), 70);
		UUID a = id(intentar(curso.alumno(), desafio));
		corregir(curso.docente(), a, false, pedido(0, "20", "Primera")).expectStatus().isOk();
		corregir(curso.docente(), a, false, pedido(1, "90", "Segunda")).expectStatus().isOk();

		List<Map<String, Object>> personal = historial(curso.docente(), a);

		assertThat(personal).extracting(r -> r.get("revision")).containsExactly(2, 1);
		assertThat(personal.get(1)).containsEntry("reason", "Primera").containsEntry("kind", "CORRECTION")
				.containsEntry("coinsMoved", -100.0).containsEntry("coinsNotRecovered", 0.0)
				.containsEntry("otherPassedAttempt", false).containsKeys("createdBy", "createdAt");
		// La primera parte de la nota automática de un práctico; de ahí en más la puso el docente.
		assertThat(nota(personal.get(1), "before")).containsEntry("gradeNotice", "ORIENTATIVE");
		assertThat(nota(personal.get(1), "after")).doesNotContainKey("gradeNotice");
		assertThat(nota(personal.get(0), "before")).doesNotContainKey("gradeNotice");

		List<Map<String, Object>> alumno = historial(curso.alumno(), a);

		assertThat(alumno).extracting(r -> r.get("reason")).containsExactly("Segunda", "Primera");
		assertThat(alumno).allSatisfy(r -> {
			assertThat(r).doesNotContainKeys("createdBy", "coinsNotRecovered", "otherPassedAttempt");
			assertThat(nota(r, "before")).doesNotContainKey("gradeNotice");
			assertThat(nota(r, "after")).doesNotContainKey("gradeNotice");
		});
	}

	@Test
	void el_historial_lo_ve_el_dueno_y_quien_ve_los_resultados() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID a = id(intentar(curso.alumno(), publicado(curso, teorico, Map.of(), 50)));
		Desafios.Cuenta lector = desafios.cuenta(curso.escuela(), Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		Desafios.Cuenta companero = desafios.cuenta(curso.escuela(), Role.STUDENT, "Companero");
		Desafios.validado(curso.docente(), companero.client(), curso.cohorte(), "2");

		assertThat(historial(curso.alumno(), a)).isEmpty();
		assertThat(historial(lector.client(), a)).isEmpty();
		assertThat(historial(curso.escuela().as(Role.ADMIN), a)).isEmpty();
		for (RestTestClient otro : List.of(companero.client(),
				desafios.cuenta(curso.escuela(), Role.PROFESSOR, "Ajeno").client(),
				organizations.create().as(Role.PROFESSOR))) {
			Desafios.get(otro, REVISIONES, a).expectStatus().isNotFound();
		}
	}

	private static Map<String, Object> pedido(int revision, String nota, String motivo) {
		return Map.of("id", UUID.randomUUID(), "expectedRevision", revision, "score", new java.math.BigDecimal(nota),
				"reason", motivo);
	}

	private static RestTestClient.ResponseSpec corregir(RestTestClient quien, UUID intento, boolean previa,
			Map<String, Object> pedido) {
		return Desafios.post(quien, CORRECCIONES + (previa ? "?preview=true" : ""), pedido, intento);
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> historial(RestTestClient quien, UUID intento) {
		return Desafios.get(quien, REVISIONES, intento).expectStatus().isOk().returnResult(List.class)
				.getResponseBody();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> nota(Map<String, Object> revision, String cual) {
		return (Map<String, Object>) revision.get(cual);
	}
}
