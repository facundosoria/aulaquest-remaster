package com.aulaquest.ai;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.id;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.challenges.ContenidoPractico;
import com.aulaquest.challenges.Correccion;
import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Una escuela con la IA prendida y una alumna de datos inventados, con un intento abierto de un desafío práctico
 * (con el contenido de prueba de {@code challenges}).
 */
record Aula(TestOrganization escuela, Desafios.Curso curso, UUID alumnaId, String correo, RestTestClient alumna,
		UUID inscripcion, UUID desafio, UUID intento) {

	static final String NOMBRE = "Zulema";
	static final String APELLIDO = "Álvarez";
	static final String LEGAJO = "LEG-48213X";
	static final String TITULO = "Recorrer una lista enlazada";

	static Aula armar(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			OrgSettings settings, ContenidoPractico practico) {
		TestOrganization escuela = organizations.create();
		TenantScope.run(escuela.id(), () -> settings.saveAndFlush(
				new AiOrgSettings(true, true, AiOrgSettings.FACTORY, UUID.randomUUID(), Instant.now())));
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Desafios.Cohorte cohorte = Desafios.cohorteActiva(docente);

		String correo = "zq-" + UUID.randomUUID().toString().substring(0, 8) + "@aulaquest.test";
		UUID alumnaId = TenantScope.call(escuela.id(), () -> accounts
				.provision(correo, NOMBRE, APELLIDO, "clave de prueba", Role.STUDENT, false).id());
		TestSession session = TestOrganization.sessionIn(
				escuela.login(correo, "clave de prueba").expectStatus().isOk().returnResult());
		RestTestClient alumna = http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();
		UUID inscripcion = Desafios.validado(docente, alumna, cohorte, LEGAJO);

		Desafios.Curso curso = new Desafios.Curso(escuela, docente, cohorte, alumna, alumnaId, inscripcion);
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of("title", TITULO, "timeLimitMinutes", 30), 80);
		UUID intento = id(abrir(alumna, desafio).expectStatus().isCreated());
		return new Aula(escuela, curso, alumnaId, correo, alumna, inscripcion, desafio, intento);
	}

	static final String URL = "/api/v1/ai/tutor/attempts/{attemptId}/messages";

	static RestTestClient.ResponseSpec escribir(RestTestClient client, UUID attemptId, String message) {
		return client.post().uri(URL, attemptId).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("message", message)).exchange();
	}
}
