package com.aulaquest.reporting;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestSession;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Lo que repiten los tests de integración de {@code reporting}: una cohorte activa armada por la API
 * de {@code courses}, con alumnos validados, y los pedidos a {@code /api/v1/reporting}. No es un bean:
 * cada test la arma con lo que le inyectaron.
 */
final class Reportes {

	static final String BASE = "/api/v1/reporting";
	static final String COURSES = "/api/v1/courses";
	static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "clave de prueba";

	private final AccountService accounts;
	private final RestTestClient http;

	Reportes(AccountService accounts, RestTestClient http) {
		this.accounts = accounts;
		this.http = http;
	}

	/** Una cuenta más de ese rol en la organización, con su sesión abierta. */
	Cuenta cuenta(TestOrganization organization, Role role, String apellido) {
		String email = apellido.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8) + "@aulaquest.test";
		UUID id = TenantScope.call(organization.id(),
				() -> accounts.provision(email, "Otra", apellido, PASSWORD, role, false).id());
		TestSession session = TestOrganization.sessionIn(
				organization.login(email, PASSWORD).expectStatus().isOk().returnResult());
		return new Cuenta(id, http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build());
	}

	record Cuenta(UUID id, RestTestClient client) {
	}

	/**
	 * Una cohorte activa que da {@code docente}. Empieza pasado mañana (UTC): así es futura en la zona de
	 * cualquier organización.
	 */
	static Cohorte cohorteActiva(RestTestClient docente) {
		UUID materia = id(post(docente, COURSES + "/course-bases", Map.of("name", "Materia " + UUID.randomUUID()))
				.expectStatus().isCreated());
		LocalDate inicio = LocalDate.now(ZoneOffset.UTC).plusDays(2);
		UUID cohort = id(post(docente, COURSES + "/cohorts", Map.of("courseBaseId", materia, "startDate",
				inicio.toString(), "endDate", inicio.plusMonths(4).toString())).expectStatus().isCreated());
		String code = (String) body(post(docente, COURSES + "/cohorts/{id}/activate", Map.of(), cohort)
				.expectStatus().isOk()).get("invitationCode");
		return new Cohorte(cohort, code);
	}

	record Cohorte(UUID id, String code) {
	}

	/** El alumno se inscribe con el código; devuelve la inscripción, pendiente. */
	static UUID inscribir(Cuenta alumno, Cohorte cohorte, String legajo) {
		return id(post(alumno.client(), COURSES + "/enrollments",
				Map.of("invitationCode", cohorte.code(), "studentNumber", legajo)).expectStatus().isCreated());
	}

	/** Se inscribe y el docente lo aprueba. */
	static UUID validado(RestTestClient docente, Cuenta alumno, Cohorte cohorte, String legajo) {
		UUID enrollment = inscribir(alumno, cohorte, legajo);
		post(docente, COURSES + "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		return enrollment;
	}

	/** Suma a la cuenta como docente de la cohorte, con ese papel. */
	static void asignar(RestTestClient docente, Cohorte cohorte, UUID accountId, String papel) {
		post(docente, COURSES + "/cohorts/{id}/professors", Map.of("accountId", accountId, "role", papel), cohorte.id())
				.expectStatus().isCreated();
	}

	static RestTestClient.ResponseSpec post(RestTestClient client, String path, Object body, Object... vars) {
		return client.post().uri(path, vars).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	static RestTestClient.ResponseSpec put(RestTestClient client, String path, Object body, Object... vars) {
		return client.put().uri(path, vars).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	static RestTestClient.ResponseSpec get(RestTestClient client, String path, Object... vars) {
		return client.get().uri(path, vars).exchange();
	}

	static RestTestClient.ResponseSpec panel(RestTestClient client, UUID cohortId) {
		return get(client, BASE + "/cohorts/{id}/panel", cohortId);
	}

	static Map<String, Object> body(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult()
				.getResponseBody();
	}

	static List<Map<String, Object>> list(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody();
	}

	@SuppressWarnings("unchecked")
	static List<Map<String, Object>> items(RestTestClient.ResponseSpec response) {
		return (List<Map<String, Object>>) body(response).get("items");
	}

	static UUID id(RestTestClient.ResponseSpec response) {
		return UUID.fromString((String) body(response).get("id"));
	}

	static void problema(RestTestClient.ResponseSpec response, int status, String type) {
		response.expectStatus().isEqualTo(status).expectBody().jsonPath("$.type").isEqualTo(PROBLEM + type);
	}
}
