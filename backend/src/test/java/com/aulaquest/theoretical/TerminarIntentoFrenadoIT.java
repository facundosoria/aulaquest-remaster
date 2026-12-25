package com.aulaquest.theoretical;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.preguntas;
import static com.aulaquest.theoretical.Teorico.responder;
import static com.aulaquest.theoretical.Teorico.revision;

/** El alumno frenado termina el intento que ya tenía abierto, y nada más: criterio 20. */
@IntegrationTest
class TerminarIntentoFrenadoIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	TerminarIntentoFrenadoIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void ve_guarda_y_entrega_lo_abierto_y_no_hace_nada_mas() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient alumno = curso.alumno();
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Teorico.publicado(curso, Map.of("timeLimitMinutes", 30),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("Verdadero o falso", true, 0)), 100));
		UUID otro = Teorico.publicado(curso, Map.of(),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("Otra", true, 0)), 100));
		UUID cerrado = id(abrir(alumno, otro).expectStatus().isCreated());
		entregar(alumno, cerrado).expectStatus().isOk();
		UUID intento = id(abrir(alumno, desafio).expectStatus().isCreated());
		publishExpired(curso);

		blocked(preguntas(alumno, cerrado));
		blocked(get(alumno, BASE + "/attempts/{id}", cerrado));
		get(alumno, BASE + "/attempts/{id}", intento).expectStatus().isOk();
		preguntas(alumno, intento).expectStatus().isOk();
		responder(alumno, intento, 1, Map.of("value", true)).expectStatus().isOk();
		blocked(revision(alumno, intento));
		blocked(abrir(alumno, otro));
		blocked(get(alumno, BASE + "/challenges/{id}/attempts/me", desafio));
		entregar(alumno, intento).expectStatus().isOk();

		blocked(responder(alumno, intento, 1, Map.of("value", false)));
		blocked(preguntas(alumno, intento));
		blocked(get(alumno, BASE + "/attempts/{id}", intento));
	}

	/** Publica el administrador y el plazo se da por vencido. */
	private void publishExpired(Desafios.Curso curso) {
		RestTestClient admin = curso.escuela().as(Role.ADMIN);
		Map<?, ?> draft = admin.put().uri("/api/v1/terms/draft").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("content", "Texto de prueba")).exchange().expectStatus().isOk()
				.expectBody(Map.class).returnResult().getResponseBody();
		admin.post().uri("/api/v1/terms/versions").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("draftId", draft.get("id"), "draftRevision", draft.get("revision"), "accept", true))
				.exchange().expectStatus().isCreated();
		jdbc.update("update identity_terms_version set published_at = now() - interval '100 days', "
				+ "required_from = now() - interval '1 day' where organization_id = ?", curso.escuela().id());
	}

	private static void blocked(RestTestClient.ResponseSpec response) {
		response.expectStatus().isForbidden().expectBody().jsonPath("$.type")
				.isEqualTo("urn:aulaquest:problem:terms-not-accepted");
	}
}
