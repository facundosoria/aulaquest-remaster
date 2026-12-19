package com.aulaquest.courses;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.BASE;
import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 19: lo de una organización no existe para otra, ni siquiera para su administrador. */
@IntegrationTest
class AislamientoCursosIT {

	private final TestOrganizations organizations;
	private final Cursos cursos;

	@Autowired
	AislamientoCursosIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
	}

	@Test
	void otra_organizacion_no_encuentra_ni_toca_nada() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID materia = materia(docente, "Historia");
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		UUID enrollment = id(post(escuela.as(Role.STUDENT), "/enrollments",
				Map.of("invitationCode", cohort.code(), "studentNumber", "1")).expectStatus().isCreated());

		TestOrganization otra = organizations.create();
		RestTestClient admin = otra.as(Role.ADMIN);
		RestTestClient suDocente = otra.as(Role.PROFESSOR);

		notFound(get(admin, "/course-bases/{id}", materia));
		notFound(admin.put().uri(BASE + "/course-bases/{id}", materia).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("name", "Robada")).exchange());
		notFound(post(admin, "/course-bases/{id}/deactivate", Map.of(), materia));
		notFound(Cursos.crearCohorte(suDocente, cursos.nuevaCohorte(otra, materia)));
		notFound(get(admin, "/cohorts/{id}", cohort.id()));
		notFound(admin.patch().uri(BASE + "/cohorts/{id}", cohort.id()).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("displayName", "Robada")).exchange());
		notFound(post(admin, "/cohorts/{id}/invitation-code", Map.of(), cohort.id()));
		notFound(get(admin, "/cohorts/{id}/professors", cohort.id()));
		notFound(post(admin, "/cohorts/{id}/professors",
				Map.of("accountId", otra.user(Role.PROFESSOR).id(), "role", "PROFESSOR"), cohort.id()));
		notFound(admin.delete().uri(BASE + "/cohorts/{id}", cohort.id()).exchange());
		notFound(get(admin, "/cohorts/{id}/enrollments", cohort.id()));
		notFound(post(suDocente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment));
		notFound(post(suDocente, "/enrollments/{id}/withdraw", Map.of("reason", "ok"), enrollment));
		// El alumno de la otra no se inscribe con el código: para él no existe.
		notFound(post(otra.as(Role.STUDENT), "/enrollments", Map.of("invitationCode", cohort.code(), "studentNumber", "1")));

		assertThat(items(get(admin, "/course-bases").expectStatus().isOk())).isEmpty();
		assertThat(items(get(admin, "/cohorts").expectStatus().isOk())).isEmpty();
		// Y en la propia todo sigue como estaba.
		get(docente, "/cohorts/{id}", cohort.id()).expectStatus().isOk().expectBody()
				.jsonPath("$.displayName").doesNotExist().jsonPath("$.status").isEqualTo("ACTIVE")
				.jsonPath("$.invitationCode").isEqualTo(cohort.code());
		assertThat(items(get(docente, "/cohorts/{id}/enrollments", cohort.id()).expectStatus().isOk()))
				.extracting(e -> e.get("status")).containsExactly("PENDING");
	}

	@Test
	void el_mismo_codigo_puede_vivir_en_dos_organizaciones() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		Cursos.Activa nuestra = cursos.cohorteActiva(escuela, escuela.as(Role.PROFESSOR));
		Cursos.Activa suya = cursos.cohorteActiva(otra, otra.as(Role.PROFESSOR));
		otra.as(Role.PROFESSOR).put().uri(BASE + "/cohorts/{id}/invitation-code", suya.id())
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("code", nuestra.code())).exchange()
				.expectStatus().isOk();

		post(escuela.as(Role.STUDENT), "/enrollments", Map.of("invitationCode", nuestra.code(), "studentNumber", "1"))
				.expectStatus().isCreated().expectBody().jsonPath("$.cohortId").isEqualTo(nuestra.id().toString());
		post(otra.as(Role.STUDENT), "/enrollments", Map.of("invitationCode", nuestra.code(), "studentNumber", "1"))
				.expectStatus().isCreated().expectBody().jsonPath("$.cohortId").isEqualTo(suya.id().toString());
	}

	private static void notFound(RestTestClient.ResponseSpec response) {
		response.expectStatus().isNotFound().expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "not-found");
	}
}
