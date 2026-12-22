package com.aulaquest.chat;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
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
 * Lo que repiten los tests de integración de {@code chat}: una cohorte activa armada por la API de
 * {@code courses}, alumnos validados, docentes con papel, y los pedidos a {@code /api/v1/chat}. No es un
 * bean: cada test la arma con lo que le inyectaron.
 */
final class Chat {

	static final String BASE = "/api/v1/chat";
	static final String COURSES = "/api/v1/courses";
	static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "clave de prueba";

	private final AccountService accounts;
	private final RestTestClient http;

	Chat(AccountService accounts, RestTestClient http) {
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
		return inscripto(curso, apellido).cuenta();
	}

	/** Un alumno más, validado, con su inscripción (para retirarlo). */
	Inscripto inscripto(Curso curso, String apellido) {
		Cuenta alumno = cuenta(curso.escuela(), Role.STUDENT, apellido);
		UUID inscripcion = validado(curso.docente(), alumno.client(), curso.cohorte(),
				"L-" + UUID.randomUUID().toString().substring(0, 6));
		return new Inscripto(alumno, inscripcion);
	}

	record Inscripto(Cuenta cuenta, UUID inscripcion) {
	}

	/** Un docente más de la organización, con ese papel en la cohorte ({@code PROFESSOR}, {@code GESTOR}, {@code PROFESSOR_READ_ONLY}). */
	Cuenta docente(Curso curso, String apellido, String papel) {
		Cuenta docente = cuenta(curso.escuela(), Role.PROFESSOR, apellido);
		asignar(curso.docente(), curso.cohorte(), docente.id(), papel);
		return docente;
	}

	/** Una cohorte activa que da {@code docente} (con papel de docente); empieza pasado mañana (UTC). */
	static Cohorte cohorteActiva(RestTestClient docente) {
		Cohorte borrador = cohorteEnBorrador(docente);
		String code = (String) body(post(docente, COURSES + "/cohorts/{id}/activate", Map.of(), borrador.id())
				.expectStatus().isOk()).get("invitationCode");
		return new Cohorte(borrador.id(), code);
	}

	/** Una cohorte en borrador: sin código de inscripción. */
	static Cohorte cohorteEnBorrador(RestTestClient docente) {
		UUID materia = id(post(docente, COURSES + "/course-bases", Map.of("name", "Materia " + UUID.randomUUID()))
				.expectStatus().isCreated());
		LocalDate inicio = LocalDate.now(ZoneOffset.UTC).plusDays(2);
		UUID cohort = id(post(docente, COURSES + "/cohorts", Map.of("courseBaseId", materia, "startDate",
				inicio.toString(), "endDate", inicio.plusMonths(4).toString())).expectStatus().isCreated());
		return new Cohorte(cohort, null);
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
		List<Map<String, Object>> items = Arrays.stream(validadas)
				.map(id -> Map.<String, Object>of("enrollmentId", id, "status", "PROMOTED")).toList();
		if (!items.isEmpty()) {
			put(docente, COURSES + "/cohorts/{id}/final-statuses", Map.of("items", items), cohorte.id())
					.expectStatus().isOk();
		}
		post(docente, COURSES + "/cohorts/{id}/archive", Map.of(), cohorte.id()).expectStatus().isOk();
	}

	/** Da de baja la cohorte (la de un borrador). */
	static void darDeBaja(RestTestClient docente, Cohorte cohorte) {
		docente.delete().uri(COURSES + "/cohorts/{id}", cohorte.id()).exchange().expectStatus().isNoContent();
	}

	/** Suma a la cuenta como docente de la cohorte, con ese papel. */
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


	// --- Pedidos a chat ---

	static RestTestClient.ResponseSpec sala(RestTestClient client, UUID cohortId) {
		return get(client, BASE + "/cohorts/{cohortId}/room", cohortId);
	}

	/** El id de la sala de la cohorte, para quien la pide (la crea la primera vez). */
	static UUID salaId(RestTestClient client, UUID cohortId) {
		return id(sala(client, cohortId).expectStatus().isOk());
	}

	static RestTestClient.ResponseSpec salaPorId(RestTestClient client, UUID roomId) {
		return get(client, BASE + "/rooms/{roomId}", roomId);
	}

	static RestTestClient.ResponseSpec salas(RestTestClient client, String consulta) {
		return client.get().uri(BASE + "/rooms?" + consulta).exchange();
	}

	static RestTestClient.ResponseSpec enviar(RestTestClient client, UUID roomId, String texto) {
		return post(client, BASE + "/rooms/{roomId}/messages", mapa("body", texto), roomId);
	}

	static RestTestClient.ResponseSpec enviarConId(RestTestClient client, UUID roomId, String idPropio, String texto) {
		return post(client, BASE + "/rooms/{roomId}/messages", mapa("clientMessageId", idPropio, "body", texto), roomId);
	}

	/** Un mensaje que se manda bien: el número que le tocó. */
	static long mandar(RestTestClient client, UUID roomId, String texto) {
		return ((Number) body(enviar(client, roomId, texto).expectStatus().isCreated()).get("seq")).longValue();
	}

	/** {@code consulta} es lo que va después del {@code ?} (puede ser vacío). */
	static RestTestClient.ResponseSpec mensajes(RestTestClient client, UUID roomId, String consulta) {
		return client.get().uri(BASE + "/rooms/{roomId}/messages?" + consulta, roomId).exchange();
	}

	static List<Long> numeros(List<Map<String, Object>> filas) {
		return filas.stream().map(fila -> ((Number) fila.get("seq")).longValue()).toList();
	}

	static RestTestClient.ResponseSpec leido(RestTestClient client, UUID roomId, Object seq) {
		return post(client, BASE + "/rooms/{roomId}/read", mapa("seq", seq), roomId);
	}

	/** El id del mensaje que se manda bien. */
	static UUID mandarId(RestTestClient client, UUID roomId, String texto) {
		return id(enviar(client, roomId, texto).expectStatus().isCreated());
	}

	static RestTestClient.ResponseSpec reportar(RestTestClient client, UUID messageId, Object motivo, String comentario) {
		return post(client, BASE + "/messages/{messageId}/reports", mapa("reason", motivo, "comment", comentario), messageId);
	}

	/** {@code consulta} es lo que va después del {@code ?} (puede ser vacío). */
	static RestTestClient.ResponseSpec reportes(RestTestClient client, UUID cohortId, String consulta) {
		return client.get().uri(BASE + "/cohorts/{cohortId}/reports?" + consulta, cohortId).exchange();
	}

	static RestTestClient.ResponseSpec resolver(RestTestClient client, UUID reportId, Object estado, String notas) {
		return post(client, BASE + "/reports/{reportId}/resolve", mapa("status", estado, "notes", notas), reportId);
	}

	static RestTestClient.ResponseSpec ocultar(RestTestClient client, UUID messageId, String motivo) {
		return post(client, BASE + "/messages/{messageId}/hide", mapa("reason", motivo), messageId);
	}

	static RestTestClient.ResponseSpec restaurar(RestTestClient client, UUID messageId) {
		return post(client, BASE + "/messages/{messageId}/restore", Map.of(), messageId);
	}

	/** Abre (o devuelve) el directo con la otra cuenta. */
	static RestTestClient.ResponseSpec abrir(RestTestClient client, UUID peerId) {
		return post(client, BASE + "/directs", mapa("peerId", peerId));
	}

	static UUID directo(RestTestClient client, UUID peerId) {
		return id(abrir(client, peerId).expectStatus().is2xxSuccessful());
	}

	static RestTestClient.ResponseSpec bloquear(RestTestClient client, UUID accountId) {
		return client.put().uri(BASE + "/blocks/{accountId}", accountId).exchange();
	}

	static RestTestClient.ResponseSpec desbloquear(RestTestClient client, UUID accountId) {
		return client.delete().uri(BASE + "/blocks/{accountId}", accountId).exchange();
	}

	static RestTestClient.ResponseSpec bloqueos(RestTestClient client) {
		return get(client, BASE + "/blocks");
	}

	static RestTestClient.ResponseSpec noLeidos(RestTestClient client) {
		return get(client, BASE + "/unread");
	}

	static long total(RestTestClient client) {
		return ((Number) body(noLeidos(client).expectStatus().isOk()).get("total")).longValue();
	}

	/** El mismo pedido de cada cliente, todos a la vez; devuelve los estados HTTP. */
	static List<Integer> simultaneos(List<RestTestClient> clientes,
			java.util.function.Function<RestTestClient, RestTestClient.ResponseSpec> pedido) throws Exception {
		java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(clientes.size());
		try {
			java.util.concurrent.CountDownLatch salida = new java.util.concurrent.CountDownLatch(1);
			List<java.util.concurrent.Future<Integer>> futuros = new ArrayList<>();
			for (RestTestClient cliente : clientes) {
				futuros.add(pool.submit(() -> {
					salida.await();
					return pedido.apply(cliente).returnResult(String.class).getStatus().value();
				}));
			}
			salida.countDown();
			List<Integer> estados = new ArrayList<>();
			for (java.util.concurrent.Future<Integer> futuro : futuros) {
				estados.add(futuro.get(30, java.util.concurrent.TimeUnit.SECONDS));
			}
			return estados;
		} finally {
			pool.shutdownNow();
		}
	}

	// --- HTTP ---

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

	/** Un texto de exactamente {@code n} caracteres (puntos de código). */
	static String texto(int n) {
		return "a".repeat(n);
	}

	static List<UUID> ids(List<Map<String, Object>> filas) {
		List<UUID> ids = new ArrayList<>();
		filas.forEach(fila -> ids.add(UUID.fromString((String) fila.get("id"))));
		return ids;
	}

	static Map<String, Object> mapa(Object... pares) {
		Map<String, Object> mapa = new HashMap<>();
		for (int i = 0; i < pares.length; i += 2) {
			mapa.put((String) pares[i], pares[i + 1]);
		}
		return mapa;
	}
}
