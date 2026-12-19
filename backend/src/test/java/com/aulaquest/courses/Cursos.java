package com.aulaquest.courses;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestSession;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Lo que repiten los tests de integración de {@code courses}: materias, cohortes y cuentas de más en
 * una organización de prueba. No es un bean: cada test la arma con lo que le inyectaron.
 */
final class Cursos {

	static final String BASE = "/api/v1/courses";
	static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "clave de prueba";

	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final RestTestClient http;

	Cursos(AccountService accounts, OrganizationSettings settings, RestTestClient http) {
		this.accounts = accounts;
		this.settings = settings;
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

	/** El día de hoy en la zona de la organización, que es el que usa {@code courses}. */
	LocalDate hoy(TestOrganization organization) {
		String zone = TenantScope.call(organization.id(), () -> settings.current().timeZone());
		return LocalDate.now(ZoneId.of(zone));
	}

	static UUID materia(RestTestClient client, String name) {
		return id(client.post().uri(BASE + "/course-bases").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("name", name)).exchange().expectStatus().isCreated());
	}

	/** Una cohorte en borrador que empieza mañana y dura cuatro meses. */
	UUID cohorte(TestOrganization organization, RestTestClient client, UUID courseBaseId) {
		return id(crearCohorte(client, nuevaCohorte(organization, courseBaseId)).expectStatus().isCreated());
	}

	/** Una cohorte activa, con su código. */
	Activa cohorteActiva(TestOrganization organization, RestTestClient client) {
		UUID cohort = cohorte(organization, client, materia(client, "Materia " + UUID.randomUUID()));
		String code = (String) body(client.post().uri(BASE + "/cohorts/{id}/activate", cohort).exchange()
				.expectStatus().isOk()).get("invitationCode");
		return new Activa(cohort, code);
	}

	record Activa(UUID id, String code) {
	}

	Map<String, Object> nuevaCohorte(TestOrganization organization, UUID courseBaseId) {
		LocalDate manana = hoy(organization).plusDays(1);
		Map<String, Object> cohort = new HashMap<>();
		cohort.put("courseBaseId", courseBaseId);
		cohort.put("startDate", manana.toString());
		cohort.put("endDate", manana.plusMonths(4).toString());
		return cohort;
	}

	static RestTestClient.ResponseSpec crearCohorte(RestTestClient client, Map<String, Object> body) {
		return client.post().uri(BASE + "/cohorts").contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	static RestTestClient.ResponseSpec post(RestTestClient client, String path, Object body, Object... vars) {
		return client.post().uri(BASE + path, vars).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	static RestTestClient.ResponseSpec get(RestTestClient client, String path, Object... vars) {
		return client.get().uri(BASE + path, vars).exchange();
	}

	static Map<String, Object> body(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult()
				.getResponseBody();
	}

	@SuppressWarnings("unchecked")
	static List<Map<String, Object>> items(RestTestClient.ResponseSpec response) {
		return (List<Map<String, Object>>) body(response).get("items");
	}

	static UUID id(RestTestClient.ResponseSpec response) {
		return UUID.fromString((String) body(response).get("id"));
	}
}
