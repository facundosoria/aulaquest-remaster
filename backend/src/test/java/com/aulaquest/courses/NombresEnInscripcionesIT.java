package com.aulaquest.courses;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.testsupport.Consultas;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Los nombres y el correo en la lista de inscripciones de una cohorte: quién los recibe y quién no. */
@IntegrationTest
class NombresEnInscripcionesIT {

	private static final String LISTA = "/cohorts/{id}/enrollments";
	private static final String[] PERSONALES = {"firstNames", "lastNames", "email"};

	private final TestOrganizations organizations;
	private final Cursos cursos;

	@Autowired
	NombresEnInscripcionesIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
	}

	@Test
	void el_docente_y_el_de_solo_lectura_ven_quien_pide_inscribirse() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		Cursos.Cuenta ana = cursos.cuenta(escuela, Role.STUDENT, "Quiroga");
		enroll(ana.client(), cohort, "100");
		Cursos.Cuenta lector = cursos.cuenta(escuela, Role.PROFESSOR, "Lector");
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", lector.id(), "role", "PROFESSOR_READ_ONLY"),
				cohort.id()).expectStatus().isCreated();

		for (RestTestClient quien : List.of(docente, lector.client(), escuela.as(Role.ADMIN))) {
			assertThat(items(get(quien, LISTA, cohort.id()).expectStatus().isOk())).singleElement()
					.satisfies(fila -> {
						assertThat(fila).containsEntry("accountId", ana.id().toString())
								.containsEntry("firstNames", "Otra").containsEntry("lastNames", "Quiroga")
								.containsEntry("studentNumber", "100");
						assertThat((String) fila.get("email")).startsWith("quiroga-").endsWith("@aulaquest.test");
					});
		}
	}

	@Test
	void ni_otro_alumno_ni_quien_no_tiene_papel_reciben_los_datos() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		RestTestClient otro = escuela.as(Role.STUDENT);
		Map<String, Object> pedido = enroll(otro, cohort, "1");
		UUID inscripcion = UUID.fromString((String) pedido.get("id"));
		enroll(cursos.cuenta(escuela, Role.STUDENT, "Quiroga").client(), cohort, "100");

		assertThat(pedido).doesNotContainKeys(PERSONALES);
		Map<String, Object> aprobada = body(post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"),
				inscripcion).expectStatus().isOk());
		assertThat(aprobada).doesNotContainKeys(PERSONALES);
		// El compañero validado sigue sin poder ver la lista, y lo suyo no lleva datos de nadie.
		get(otro, LISTA, cohort.id()).expectStatus().isForbidden();
		assertThat(get(otro, "/enrollments/me").expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { })
				.returnResult().getResponseBody()).singleElement()
				.satisfies(mia -> assertThat(mia).doesNotContainKeys(PERSONALES));
		get(cursos.cuenta(escuela, Role.PROFESSOR, "Ajeno").client(), LISTA, cohort.id()).expectStatus().isForbidden();
		get(escuela.as(Role.GESTOR), LISTA, cohort.id()).expectStatus().isForbidden();
	}

	@Test
	void los_datos_de_la_pagina_se_leen_de_una_vez() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		enroll(cursos.cuenta(escuela, Role.STUDENT, "Primero").client(), cohort, "1");
		Runnable listar = () -> get(docente, LISTA, cohort.id()).expectStatus().isOk();
		long conUno = Consultas.de(listar);

		for (String legajo : List.of("2", "3", "4")) {
			enroll(cursos.cuenta(escuela, Role.STUDENT, "Alumno" + legajo).client(), cohort, legajo);
		}

		assertThat(items(get(docente, LISTA, cohort.id()))).hasSize(4).allSatisfy(
				fila -> assertThat(fila.get("email")).isNotNull());
		assertThat(Consultas.de(listar)).isEqualTo(conUno);
	}

	private static Map<String, Object> enroll(RestTestClient alumno, Cursos.Activa cohort, String legajo) {
		Map<String, Object> creada = body(post(alumno, "/enrollments",
				Map.of("invitationCode", cohort.code(), "studentNumber", legajo)).expectStatus().isCreated());
		return creada;
	}
}
