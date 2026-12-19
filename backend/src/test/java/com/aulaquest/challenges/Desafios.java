package com.aulaquest.challenges;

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
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Lo que repiten los tests de integración de {@code challenges}: una cohorte activa armada por la API de
 * {@code courses}, alumnos validados, parámetros cambiados por la API de {@code administration} y los
 * pedidos a {@code /api/v1/challenges}. No es un bean: cada test la arma con lo que le inyectaron.
 */
public final class Desafios {

	public static final String BASE = "/api/v1/challenges";
	public static final String COURSES = "/api/v1/courses";
	public static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "clave de prueba";

	private final AccountService accounts;
	private final RestTestClient http;

	public Desafios(AccountService accounts, RestTestClient http) {
		this.accounts = accounts;
		this.http = http;
	}

	/** Una cuenta más de ese rol en la organización, con su sesión abierta. */
	public Cuenta cuenta(TestOrganization organization, Role role, String apellido) {
		String email = apellido.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8) + "@aulaquest.test";
		UUID id = TenantScope.call(organization.id(),
				() -> accounts.provision(email, "Otra", apellido, PASSWORD, role, false).id());
		TestSession session = TestOrganization.sessionIn(
				organization.login(email, PASSWORD).expectStatus().isOk().returnResult());
		return new Cuenta(id, http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build());
	}

	public record Cuenta(UUID id, RestTestClient client) {
	}

	/** Una cohorte activa que da {@code docente} (con papel de docente); empieza pasado mañana (UTC). */
	public static Cohorte cohorteActiva(RestTestClient docente) {
		UUID materia = id(post(docente, COURSES + "/course-bases", Map.of("name", "Materia " + UUID.randomUUID()))
				.expectStatus().isCreated());
		LocalDate inicio = LocalDate.now(ZoneOffset.UTC).plusDays(2);
		UUID cohort = id(post(docente, COURSES + "/cohorts", Map.of("courseBaseId", materia, "startDate",
				inicio.toString(), "endDate", inicio.plusMonths(4).toString())).expectStatus().isCreated());
		String code = (String) body(post(docente, COURSES + "/cohorts/{id}/activate", Map.of(), cohort)
				.expectStatus().isOk()).get("invitationCode");
		return new Cohorte(cohort, code);
	}

	public record Cohorte(UUID id, String code) {
	}

	public static UUID inscribir(RestTestClient alumno, Cohorte cohorte, String legajo) {
		return id(post(alumno, COURSES + "/enrollments",
				Map.of("invitationCode", cohorte.code(), "studentNumber", legajo)).expectStatus().isCreated());
	}

	/** Se inscribe y el docente lo aprueba. Devuelve la inscripción. */
	public static UUID validado(RestTestClient docente, RestTestClient alumno, Cohorte cohorte, String legajo) {
		UUID enrollment = inscribir(alumno, cohorte, legajo);
		post(docente, COURSES + "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		return enrollment;
	}

	public static void retirar(RestTestClient docente, UUID enrollment) {
		post(docente, COURSES + "/enrollments/{id}/withdraw", Map.of("reason", "baja"), enrollment).expectStatus().isOk();
	}

	/** Archiva la cohorte: primero la condición final de cada inscripción validada. */
	public static RestTestClient.ResponseSpec archivarCohorte(RestTestClient docente, Cohorte cohorte, UUID... validadas) {
		List<Map<String, Object>> items = java.util.Arrays.stream(validadas)
				.map(id -> Map.<String, Object>of("enrollmentId", id, "status", "PROMOTED")).toList();
		if (!items.isEmpty()) {
			put(docente, COURSES + "/cohorts/{id}/final-statuses", Map.of("items", items), cohorte.id())
					.expectStatus().isOk();
		}
		return post(docente, COURSES + "/cohorts/{id}/archive", Map.of(), cohorte.id());
	}

	/** Suma a la cuenta como docente de la cohorte, con ese papel ({@code PROFESSOR}, {@code GESTOR}, {@code PROFESSOR_READ_ONLY}). */
	public static void asignar(RestTestClient docente, Cohorte cohorte, UUID accountId, String papel) {
		post(docente, COURSES + "/cohorts/{id}/professors", Map.of("accountId", accountId, "role", papel), cohorte.id())
				.expectStatus().isCreated();
	}

	/** Un parámetro de la organización, por la API de {@code administration}. */
	public static void parametro(TestOrganization organization, String clave, Object valor) {
		Map<String, Object> body = new HashMap<>();
		body.put("value", valor);
		body.put("reason", "prueba de challenges");
		organization.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/{key}", clave)
				.contentType(MediaType.APPLICATION_JSON).body(body).exchange().expectStatus().isOk();
	}

	/** Un desafío teórico en borrador con esos datos además de título y dificultad. */
	public static UUID crear(RestTestClient docente, UUID cohortId, Map<String, Object> datos) {
		return id(crearPedido(docente, cohortId, datos).expectStatus().isCreated());
	}

	public static RestTestClient.ResponseSpec crearPedido(RestTestClient client, UUID cohortId, Map<String, Object> datos) {
		Map<String, Object> pedido = new HashMap<>();
		pedido.put("kind", "THEORETICAL");
		pedido.put("title", "Desafío " + UUID.randomUUID().toString().substring(0, 8));
		pedido.put("difficulty", "MEDIUM");
		pedido.putAll(datos);
		return post(client, BASE + "/cohorts/{cohortId}/challenges", pedido, cohortId);
	}

	public static RestTestClient.ResponseSpec publicar(RestTestClient client, UUID challengeId) {
		return post(client, BASE + "/challenges/{id}/publish", Map.of(), challengeId);
	}

	public static RestTestClient.ResponseSpec archivar(RestTestClient client, UUID challengeId) {
		return post(client, BASE + "/challenges/{id}/archive", Map.of(), challengeId);
	}

	public static RestTestClient.ResponseSpec editar(RestTestClient client, UUID challengeId, Map<String, Object> cambios) {
		return client.patch().uri(BASE + "/challenges/{id}", challengeId).contentType(MediaType.APPLICATION_JSON)
				.body(cambios).exchange();
	}

	public static RestTestClient.ResponseSpec cuentaPropia(RestTestClient alumno, UUID cohortId) {
		return get(alumno, "/api/v1/economy/cohorts/{cohortId}/accounts/me", cohortId);
	}

	public static RestTestClient.ResponseSpec abrir(RestTestClient alumno, UUID challengeId) {
		return post(alumno, BASE + "/challenges/{id}/attempts", Map.of(), challengeId);
	}

	public static RestTestClient.ResponseSpec entregar(RestTestClient alumno, UUID attemptId) {
		return post(alumno, BASE + "/attempts/{id}/submit", Map.of(), attemptId);
	}

	/** Una organización nueva con una cohorte activa del docente y el alumno de la organización validado. */
	public static Curso curso(TestOrganization escuela) {
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cohorte cohorte = cohorteActiva(docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID inscripcion = validado(docente, alumno, cohorte, "L-" + UUID.randomUUID().toString().substring(0, 6));
		return new Curso(escuela, docente, cohorte, alumno, escuela.user(Role.STUDENT).id(), inscripcion);
	}

	public record Curso(TestOrganization escuela, RestTestClient docente, Cohorte cohorte, RestTestClient alumno, UUID alumnoId,
			UUID inscripcion) {
	}

	/** Un desafío publicado con el contenido de prueba programado: listo y con esas notas, en orden. */
	public static UUID publicado(Curso curso, DesafiosIT.Contenido contenido, Map<String, Object> datos, double... notas) {
		UUID desafio = crear(curso.docente(), curso.cohorte().id(), datos);
		contenido.programar(desafio).notas(notas);
		publicar(curso.docente(), desafio).expectStatus().isOk();
		return desafio;
	}

	/** Abre (201) y entrega; devuelve el intento entregado. */
	public static Map<String, Object> intentar(RestTestClient alumno, UUID desafio) {
		UUID intento = id(abrir(alumno, desafio).expectStatus().isCreated());
		return body(entregar(alumno, intento).expectStatus().isOk());
	}

	/** Vidas, reservadas y saldo de la cuenta de economy del alumno, leídos de la base. */
	public static Map<String, Object> cuenta(org.springframework.jdbc.core.JdbcTemplate jdbc, UUID cohortId, UUID studentId) {
		return jdbc.queryForMap("SELECT lives, reserved_lives, balance FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				cohortId, studentId);
	}

	public static RestTestClient.ResponseSpec post(RestTestClient client, String path, Object body, Object... vars) {
		return client.post().uri(path, vars).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	public static RestTestClient.ResponseSpec put(RestTestClient client, String path, Object body, Object... vars) {
		return client.put().uri(path, vars).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	public static RestTestClient.ResponseSpec get(RestTestClient client, String path, Object... vars) {
		return client.get().uri(path, vars).exchange();
	}

	public static Map<String, Object> body(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult()
				.getResponseBody();
	}

	public static List<Map<String, Object>> list(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody();
	}

	@SuppressWarnings("unchecked")
	public static List<Map<String, Object>> items(RestTestClient.ResponseSpec response) {
		return (List<Map<String, Object>>) body(response).get("items");
	}

	public static UUID id(RestTestClient.ResponseSpec response) {
		return UUID.fromString((String) body(response).get("id"));
	}

	public static void problema(RestTestClient.ResponseSpec response, int status, String type) {
		response.expectStatus().isEqualTo(status).expectBody().jsonPath("$.type").isEqualTo(PROBLEM + type);
	}
}
