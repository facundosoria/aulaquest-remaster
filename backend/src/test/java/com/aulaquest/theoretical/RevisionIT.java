package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.responder;
import static com.aulaquest.theoretical.Teorico.revision;
import static org.assertj.core.api.Assertions.assertThat;

/** La revisión de un intento cerrado (criterios 18 y 19). */
@IntegrationTest
class RevisionIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;

	@Autowired
	RevisionIT(TestOrganizations organizations, AccountService accounts, RestTestClient http) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
	}

	/** Criterio 18 con ON_PASS: desaprobado, sin clave ni puntos; aprobado, con todo; abierto, 409. */
	@Test
	void con_on_pass_la_correccion_se_ve_solo_del_intento_aprobado() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = desafio(curso, "ON_PASS");

		UUID desaprobado = intento(curso, desafio, false);
		String crudo = Teorico.crudo(revision(curso.alumno(), desaprobado).expectStatus().isOk()
				.expectHeader().valueEquals("Cache-Control", "no-store"));
		assertThat(crudo).doesNotContain("answerKey").doesNotContain("earned").doesNotContain("clave-de-la-corta");
		Map<String, Object> sinCorreccion = body(revision(curso.alumno(), desaprobado));
		assertThat(sinCorreccion).containsEntry("correctionVisible", false);
		assertThat(preguntas(sinCorreccion)).extracting(p -> p.get("answer"))
				.containsExactly(Map.of("value", false), Map.of("text", "otra cosa"));

		UUID aprobado = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		problema(revision(curso.alumno(), aprobado), 409, "conflict");
		responder(curso.alumno(), aprobado, 1, Map.of("value", true)).expectStatus().isOk();
		responder(curso.alumno(), aprobado, 2, Map.of("text", "clave-de-la-corta")).expectStatus().isOk();
		entregar(curso.alumno(), aprobado).expectStatus().isOk();
		Map<String, Object> conCorreccion = body(revision(curso.alumno(), aprobado).expectStatus().isOk());
		assertThat(conCorreccion).containsEntry("correctionVisible", true);
		assertThat(preguntas(conCorreccion)).extracting(p -> p.get("earned")).containsExactly(50.0, 50.0);
		assertThat(preguntas(conCorreccion)).extracting(p -> p.get("answerKey")).containsExactly(
				Map.of("value", true, "floor", 0), Map.of("accepted", List.of("clave-de-la-corta"), "typoTolerance", false));
		// El desaprobado sigue sin corrección aunque después aprobó otro.
		assertThat(body(revision(curso.alumno(), desaprobado))).containsEntry("correctionVisible", false);
	}

	/** Criterio 18 con NEVER: ni aprobado ve la clave. */
	@Test
	void con_never_el_alumno_nunca_ve_la_clave() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = desafio(curso, "NEVER");
		UUID aprobado = intento(curso, desafio, true);

		assertThat(Teorico.crudo(revision(curso.alumno(), aprobado).expectStatus().isOk())).doesNotContain("answerKey")
				.doesNotContain("earned").doesNotContain("clave-de-la-corta\"]");
		assertThat(body(revision(curso.alumno(), aprobado))).containsEntry("correctionVisible", false);
	}

	/** Criterio 19: el docente con papel ve las respuestas con la clave y los puntos; sin papel, 403. */
	@Test
	void el_docente_con_papel_ve_la_correccion_y_sin_papel_no() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = desafio(curso, "NEVER");
		UUID intento = intento(curso, desafio, false);
		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");

		for (RestTestClient quien : List.of(curso.docente(), lector.client(), escuela.as(Role.ADMIN))) {
			Map<String, Object> vista = body(revision(quien, intento).expectStatus().isOk());
			assertThat(vista).containsEntry("correctionVisible", true);
			assertThat(preguntas(vista)).extracting(p -> p.get("earned")).containsExactly(0.0, 0.0);
			assertThat(preguntas(vista)).allSatisfy(p -> assertThat(p.get("answerKey")).isNotNull());
		}
		Desafios.Cuenta sinPapel = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		problema(revision(sinPapel.client(), intento), 403, "forbidden");
	}

	/** Un desafío con verdadero o falso (1) y respuesta corta (2), 50 puntos cada una, con ese correctionRelease. */
	private static UUID desafio(Desafios.Curso curso, String release) {
		UUID cohorte = curso.cohorte().id();
		return Teorico.publicado(curso, Map.of("correctionRelease", release, "retries", 3),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("Verdadero o falso", true, 0)), 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.respuestaCorta("Respuesta corta", "clave-de-la-corta")), 50));
	}

	private static UUID intento(Desafios.Curso curso, UUID desafio, boolean bien) {
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		responder(curso.alumno(), intento, 1, Map.of("value", bien)).expectStatus().isOk();
		responder(curso.alumno(), intento, 2, Map.of("text", bien ? "clave-de-la-corta" : "otra cosa")).expectStatus().isOk();
		entregar(curso.alumno(), intento).expectStatus().isOk();
		return intento;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> preguntas(Map<String, Object> revision) {
		return (List<Map<String, Object>>) revision.get("questions");
	}
}
