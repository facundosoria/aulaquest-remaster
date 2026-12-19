package com.aulaquest.economy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestSession;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo que repiten los tests de integración de {@code economy}: una cohorte activa armada por la API de
 * {@code courses}, alumnos validados, {@code PAR-12} cambiado por la API de {@code administration} y
 * los pedidos a {@code /api/v1/economy}. No es un bean: cada test la arma con lo que le inyectaron.
 */
final class Economia {

	static final String BASE = "/api/v1/economy/cohorts/{cohortId}";
	static final String COURSES = "/api/v1/courses";
	static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "clave de prueba";

	private final AccountService accounts;
	private final RestTestClient http;

	Economia(AccountService accounts, RestTestClient http) {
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

	/** Una cohorte activa que da {@code docente}; empieza pasado mañana (UTC). */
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
	static UUID inscribir(RestTestClient alumno, Cohorte cohorte, String legajo) {
		return id(post(alumno, COURSES + "/enrollments",
				Map.of("invitationCode", cohorte.code(), "studentNumber", legajo)).expectStatus().isCreated());
	}

	/** Se inscribe y el docente lo aprueba: ahí {@code economy} abre la cuenta. */
	static UUID validado(RestTestClient docente, RestTestClient alumno, Cohorte cohorte, String legajo) {
		UUID enrollment = inscribir(alumno, cohorte, legajo);
		post(docente, COURSES + "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		return enrollment;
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

	/** Suma a la cuenta como docente de la cohorte, con ese papel. */
	static void asignar(RestTestClient docente, Cohorte cohorte, UUID accountId, String papel) {
		post(docente, COURSES + "/cohorts/{id}/professors", Map.of("accountId", accountId, "role", papel), cohorte.id())
				.expectStatus().isCreated();
	}

	/** {@code PAR-12} de la organización, por la API de {@code administration}. */
	static void vidas(TestOrganization organization, int iniciales, int maximo) {
		Map<String, Object> body = new HashMap<>();
		body.put("value", Map.of("initial_lives", iniciales, "max_lives", maximo));
		body.put("reason", "prueba de economy");
		organization.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/{key}", "PAR-12")
				.contentType(MediaType.APPLICATION_JSON).body(body).exchange().expectStatus().isOk();
	}

	static RestTestClient.ResponseSpec cuentaPropia(RestTestClient alumno, UUID cohortId) {
		return get(alumno, BASE + "/accounts/me", cohortId);
	}

	/** Un ajuste con un id nuevo. */
	static RestTestClient.ResponseSpec ajuste(RestTestClient client, UUID cohortId, String operacion, Object monto,
			String concepto, String motivo, List<UUID> alumnos) {
		return ajuste(client, cohortId, UUID.randomUUID(), operacion, monto, concepto, motivo, alumnos);
	}

	static RestTestClient.ResponseSpec ajuste(RestTestClient client, UUID cohortId, UUID grantId, String operacion,
			Object monto, String concepto, String motivo, List<UUID> alumnos) {
		Map<String, Object> pedido = new HashMap<>();
		pedido.put("grantId", grantId);
		pedido.put("operation", operacion);
		pedido.put("amount", monto);
		pedido.put("concept", concepto);
		pedido.put("reason", motivo);
		pedido.put("studentIds", alumnos);
		return post(client, BASE + "/coin-grants", pedido, cohortId);
	}

	static RestTestClient.ResponseSpec anular(RestTestClient client, UUID cohortId, UUID entryId, UUID voidId) {
		Map<String, Object> pedido = new HashMap<>();
		pedido.put("voidId", voidId);
		return post(client, BASE + "/coin-grants/entries/{entryId}/void", pedido, cohortId, entryId);
	}

	/**
	 * Lleva el saldo de la cuenta a {@code monto} más de lo que tiene con un asiento escrito desde el test:
	 * para los bordes del máximo, que un ajuste (hasta 1.000.000) no alcanza. Las invariantes siguen
	 * valiendo: el asiento está en el libro y deja el saldo de la cuenta.
	 */
	static void llenar(JdbcTemplate jdbc, UUID cohortId, UUID studentId, String monto) {
		jdbc.update("""
				INSERT INTO economy_coin_entry (id, organization_id, account_id, type, amount, balance_after, reference_id,
				    created_at)
				SELECT gen_random_uuid(), organization_id, id, 'MANUAL_GRANT_CREDIT', CAST(? AS numeric),
				    balance + CAST(? AS numeric), gen_random_uuid(), clock_timestamp()
				FROM economy_account WHERE cohort_id = ? AND student_id = ?""", monto, monto, cohortId, studentId);
		jdbc.update("UPDATE economy_account SET balance = balance + CAST(? AS numeric) WHERE cohort_id = ? AND student_id = ?",
				monto, cohortId, studentId);
	}

	/** Lo que haría otro módulo: llama al {@code spi} en su transacción y en su organización. */
	static <T> T en(UUID organizationId, TransactionTemplate transaction, Supplier<T> trabajo) {
		return TenantScope.call(organizationId, () -> transaction.execute(tx -> trabajo.get()));
	}

	static BigDecimal saldo(Map<String, Object> cuenta) {
		return new BigDecimal(cuenta.get("balance").toString());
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
