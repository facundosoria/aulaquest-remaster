package com.aulaquest.platform.api;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lo que PostgreSQL no puede guardar (un U+0000 o una fecha absurda) se rechaza con 400 antes de llegar a la base
 * ({@code PLAN.md} §11 n.º 221 y 222).
 */
@IntegrationTest
class EntradasQueNoSeGuardanIT {

	private static final String NUL = "a\u0000b";

	private final TestOrganizations organizations;

	@Autowired
	EntradasQueNoSeGuardanIT(TestOrganizations organizations) {
		this.organizations = organizations;
	}

	@Test
	void entrar_con_nul_es_400_exista_o_no_la_cuenta() {
		TestOrganization escuela = organizations.create();
		TestUser real = escuela.user(Role.STUDENT);

		rechazado(escuela.login(real.email(), NUL));
		rechazado(escuela.login("nadie@aulaquest.test", NUL));
		rechazado(escuela.login(real.email() + NUL, real.password()));
	}

	@Test
	void un_nul_en_un_valor_en_un_nombre_de_campo_o_anidado_es_400() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);

		rechazado(post(docente, "/api/v1/courses/course-bases", Map.of("name", NUL)));
		rechazado(post(docente, "/api/v1/courses/course-bases", Map.of("name", "Materia", NUL, "x")));
		rechazado(post(docente, "/api/v1/courses/course-bases",
				Map.of("name", "Materia", "otra", Map.of("lista", List.of(NUL)))));
		rechazado(escuela.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/{key}", "PAR-12")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("value", Map.of("initial_lives", 1, "max_lives", 3), "reason", NUL)).exchange());
	}

	@Test
	void un_nul_en_un_parametro_de_consulta_es_400_y_sin_sesion_sigue_siendo_401() {
		TestOrganization escuela = organizations.create();

		rechazado(escuela.as(Role.ADMIN).get().uri("/api/v1/accounts?page=0&x={x}", NUL).exchange());
		escuela.login("nadie@aulaquest.test", "x").expectStatus().isUnauthorized();
		organizations.create().as(Role.STUDENT).get().uri("/api/v1/accounts").exchange().expectStatus().isForbidden();
	}

	@Test
	void una_fecha_fuera_de_rango_es_400_y_los_bordes_se_leen() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		String materia = (String) body(post(docente, "/api/v1/courses/course-bases",
				Map.of("name", "Materia " + UUID.randomUUID())).expectStatus().isCreated()).get("id");
		LocalDate inicio = LocalDate.now(ZoneOffset.UTC).plusDays(2);

		for (String fin : List.of("+999999999-12-31", "+10000-01-01", "1899-12-31", "-4800-01-01")) {
			rechazado(post(docente, "/api/v1/courses/cohorts",
					Map.of("courseBaseId", materia, "startDate", inicio.toString(), "endDate", fin)));
		}
		post(docente, "/api/v1/courses/cohorts",
				Map.of("courseBaseId", materia, "startDate", inicio.toString(), "endDate", "9999-12-31"))
				.expectStatus().isCreated();
	}

	private static RestTestClient.ResponseSpec post(RestTestClient client, String path, Object body) {
		return client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	private static void rechazado(RestTestClient.ResponseSpec response) {
		Map<String, Object> problem = body(response.expectStatus().isBadRequest());
		assertThat(problem).containsEntry("type", "urn:aulaquest:problem:validation-error");
	}

	private static Map<String, Object> body(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult()
				.getResponseBody();
	}
}
