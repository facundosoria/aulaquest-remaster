package com.aulaquest.market;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Lo que repiten los tests de integración de {@code market}: una cohorte activa armada por la API de
 * {@code courses}, alumnos validados, monedas dadas por la API de {@code economy} y los pedidos a
 * {@code /api/v1/market}. No es un bean: cada test la arma con lo que le inyectaron.
 */
final class Mercado {

	static final String BASE = "/api/v1/market";
	static final String COURSES = "/api/v1/courses";
	static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "clave de prueba";

	private final AccountService accounts;
	private final RestTestClient http;

	Mercado(AccountService accounts, RestTestClient http) {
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

	/** Un alumno más de la organización, validado en la cohorte. */
	Cuenta alumno(Curso curso, String apellido) {
		Cuenta alumno = cuenta(curso.escuela(), Role.STUDENT, apellido);
		validado(curso.docente(), alumno.client(), curso.cohorte(), "L-" + UUID.randomUUID().toString().substring(0, 6));
		return alumno;
	}

	/** Una cohorte activa que da {@code docente} (con papel de docente); empieza pasado mañana (UTC). */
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

	/** Se inscribe con el código y el docente lo aprueba. Devuelve la inscripción. */
	static UUID validado(RestTestClient docente, RestTestClient alumno, Cohorte cohorte, String legajo) {
		UUID enrollment = id(post(alumno, COURSES + "/enrollments",
				Map.of("invitationCode", cohorte.code(), "studentNumber", legajo)).expectStatus().isCreated());
		post(docente, COURSES + "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		return enrollment;
	}

	/** Se inscribe con el código y queda pendiente. */
	static UUID pendiente(RestTestClient alumno, Cohorte cohorte) {
		return id(post(alumno, COURSES + "/enrollments", Map.of("invitationCode", cohorte.code(), "studentNumber",
				"L-" + UUID.randomUUID().toString().substring(0, 6))).expectStatus().isCreated());
	}

	static void retirar(RestTestClient docente, UUID enrollment) {
		post(docente, COURSES + "/enrollments/{id}/withdraw", Map.of("reason", "baja"), enrollment).expectStatus().isOk();
	}

	/** Archiva la cohorte: primero la condición final de cada inscripción validada. */
	static void archivar(RestTestClient docente, Cohorte cohorte, UUID... validadas) {
		List<Map<String, Object>> items = java.util.Arrays.stream(validadas)
				.map(id -> Map.<String, Object>of("enrollmentId", id, "status", "PROMOTED")).toList();
		if (!items.isEmpty()) {
			put(docente, COURSES + "/cohorts/{id}/final-statuses", Map.of("items", items), cohorte.id())
					.expectStatus().isOk();
		}
		post(docente, COURSES + "/cohorts/{id}/archive", Map.of(), cohorte.id()).expectStatus().isOk();
	}

	/** Suma a la cuenta como docente de la cohorte, con ese papel ({@code PROFESSOR}, {@code GESTOR}, {@code PROFESSOR_READ_ONLY}). */
	static void asignar(RestTestClient docente, Cohorte cohorte, UUID accountId, String papel) {
		post(docente, COURSES + "/cohorts/{id}/professors", Map.of("accountId", accountId, "role", papel), cohorte.id())
				.expectStatus().isCreated();
	}

	/** Una organización nueva con una cohorte activa del docente y el alumno de la organización validado. */
	static Curso curso(TestOrganization escuela) {
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cohorte cohorte = cohorteActiva(docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID inscripcion = validado(docente, alumno, cohorte, "L-" + UUID.randomUUID().toString().substring(0, 6));
		return new Curso(escuela, docente, cohorte, alumno, escuela.user(Role.STUDENT).id(), inscripcion);
	}

	record Curso(TestOrganization escuela, RestTestClient docente, Cohorte cohorte, RestTestClient alumno, UUID alumnoId,
			UUID inscripcion) {
	}

	/** {@code PAR-12} de la organización, por la API de {@code administration}. */
	static void vidas(TestOrganization organization, int iniciales, int maximo) {
		Map<String, Object> body = new HashMap<>();
		body.put("value", Map.of("initial_lives", iniciales, "max_lives", maximo));
		body.put("reason", "prueba de market");
		organization.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/{key}", "PAR-12")
				.contentType(MediaType.APPLICATION_JSON).body(body).exchange().expectStatus().isOk();
	}

	/** El docente le da monedas al alumno por la API de {@code economy}. */
	static void dar(RestTestClient docente, UUID cohortId, UUID alumnoId, int monto) {
		Map<String, Object> pedido = new HashMap<>();
		pedido.put("grantId", UUID.randomUUID());
		pedido.put("operation", "CREDIT");
		pedido.put("amount", monto);
		pedido.put("concept", "WELCOME_PACKAGE");
		pedido.put("studentIds", List.of(alumnoId));
		post(docente, "/api/v1/economy/cohorts/{cohortId}/coin-grants", pedido, cohortId).expectStatus().isCreated();
	}

	static RestTestClient.ResponseSpec plantillas(RestTestClient client) {
		return get(client, BASE + "/templates");
	}

	/** Publica una oferta desde esa plantilla, con nombre y precio, y lo demás que diga {@code datos}. */
	static RestTestClient.ResponseSpec publicar(RestTestClient client, UUID cohortId, String plantilla, int precio,
			Map<String, Object> datos) {
		Map<String, Object> pedido = new HashMap<>();
		pedido.put("templateKey", plantilla);
		pedido.put("name", "Oferta " + UUID.randomUUID().toString().substring(0, 8));
		pedido.put("price", precio);
		pedido.putAll(datos);
		return post(client, BASE + "/cohorts/{cohortId}/offers", pedido, cohortId);
	}

	/** Un escudo de ese precio y ese stock ({@code null}: sin límite), publicado por el docente. */
	static UUID escudo(Curso curso, int precio, Integer stock) {
		Map<String, Object> datos = new HashMap<>();
		datos.put("totalStock", stock);
		return id(publicar(curso.docente(), curso.cohorte().id(), "tpl-shield-base", precio, datos).expectStatus().isCreated());
	}

	static RestTestClient.ResponseSpec editar(RestTestClient client, UUID cohortId, UUID offerId, Map<String, Object> cambios) {
		return client.patch().uri(BASE + "/cohorts/{cohortId}/offers/{offerId}", cohortId, offerId)
				.contentType(MediaType.APPLICATION_JSON).body(cambios).exchange();
	}

	static RestTestClient.ResponseSpec oferta(RestTestClient client, UUID cohortId, UUID offerId) {
		return get(client, BASE + "/cohorts/{cohortId}/offers/{offerId}", cohortId, offerId);
	}

	static RestTestClient.ResponseSpec ofertas(RestTestClient client, UUID cohortId) {
		return get(client, BASE + "/cohorts/{cohortId}/offers", cohortId);
	}

	static RestTestClient.ResponseSpec tienda(RestTestClient client, UUID cohortId) {
		return get(client, BASE + "/cohorts/{cohortId}/store", cohortId);
	}

	static RestTestClient.ResponseSpec comprar(RestTestClient client, UUID cohortId, UUID offerId, String clave) {
		Map<String, Object> pedido = new HashMap<>();
		pedido.put("offerId", offerId);
		pedido.put("idempotencyKey", clave);
		return post(client, BASE + "/cohorts/{cohortId}/orders", pedido, cohortId);
	}

	static RestTestClient.ResponseSpec compras(RestTestClient client) {
		return get(client, BASE + "/orders/me");
	}

	/** Saldo, vidas y estado de la cuenta de {@code economy} del alumno, leídos de la base. */
	static Map<String, Object> cuenta(JdbcTemplate jdbc, UUID cohortId, UUID studentId) {
		return jdbc.queryForMap("SELECT balance, lives, status FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				cohortId, studentId);
	}

	/** Stock y ventas de la oferta, leídos de la base. */
	static Map<String, Object> stock(JdbcTemplate jdbc, UUID offerId) {
		return jdbc.queryForMap("SELECT total_stock, available_stock, units_sold FROM market_offer WHERE id = ?", offerId);
	}

	static int compras(JdbcTemplate jdbc, UUID studentId) {
		return jdbc.queryForObject("SELECT count(*) FROM market_order WHERE student_id = ?", Integer.class, studentId);
	}

	static int cobros(JdbcTemplate jdbc, UUID cohortId) {
		return jdbc.queryForObject("SELECT count(*) FROM economy_coin_entry e JOIN economy_account a ON a.id = e.account_id"
				+ " WHERE a.cohort_id = ? AND e.type = 'PURCHASE_DEBIT'", Integer.class, cohortId);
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
