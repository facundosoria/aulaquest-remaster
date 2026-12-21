package com.aulaquest.community;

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
 * Lo que repiten los tests de integración de {@code community}: una cohorte activa armada por la API de
 * {@code courses}, alumnos validados, docentes con papel, y los pedidos a {@code /api/v1/community}. No es un
 * bean: cada test la arma con lo que le inyectaron.
 */
final class Comunidad {

	static final String BASE = "/api/v1/community";
	static final String COURSES = "/api/v1/courses";
	static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "clave de prueba";

	private final AccountService accounts;
	private final RestTestClient http;

	Comunidad(AccountService accounts, RestTestClient http) {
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

	// --- Pedidos a community ---

	static RestTestClient.ResponseSpec comunidad(RestTestClient client, UUID cohortId) {
		return get(client, BASE + "/cohorts/{cohortId}", cohortId);
	}

	static RestTestClient.ResponseSpec foros(RestTestClient client, UUID cohortId) {
		return get(client, BASE + "/cohorts/{cohortId}/forums", cohortId);
	}

	/** Crea un foro con ese título. */
	static RestTestClient.ResponseSpec crearForo(RestTestClient client, UUID cohortId, String titulo) {
		return post(client, BASE + "/cohorts/{cohortId}/forums", Map.of("title", titulo), cohortId);
	}

	/** Un foro que crea el docente de la cohorte. */
	static UUID foro(Curso curso) {
		return id(crearForo(curso.docente(), curso.cohorte().id(), "Foro " + UUID.randomUUID()).expectStatus().isCreated());
	}

	static RestTestClient.ResponseSpec editarForo(RestTestClient client, UUID forumId, Map<String, Object> cambios) {
		return client.patch().uri(BASE + "/forums/{forumId}", forumId).contentType(MediaType.APPLICATION_JSON)
				.body(cambios).exchange();
	}

	static RestTestClient.ResponseSpec ordenarForos(RestTestClient client, UUID cohortId, List<UUID> orden) {
		return put(client, BASE + "/cohorts/{cohortId}/forums/order", Map.of("forumIds", orden), cohortId);
	}

	static RestTestClient.ResponseSpec archivarForo(RestTestClient client, UUID forumId) {
		return post(client, BASE + "/forums/{forumId}/archive", Map.of(), forumId);
	}

	// --- Publicaciones, respuestas, comentarios y votos ---

	static final String CUERPO = "¿Cómo se resuelve el ejercicio 3 del práctico?";

	static RestTestClient.ResponseSpec publicar(RestTestClient client, UUID forumId, String titulo, String cuerpo,
			List<String> etiquetas) {
		return post(client, BASE + "/forums/{forumId}/posts", mapa("title", titulo, "body", cuerpo, "tags", etiquetas), forumId);
	}

	/** Una pregunta con título y cuerpo válidos, sin etiquetas. */
	static UUID pregunta(RestTestClient client, UUID forumId) {
		return id(publicar(client, forumId, "Duda sobre el práctico " + UUID.randomUUID().toString().substring(0, 8), CUERPO,
				List.of()).expectStatus().isCreated());
	}

	static RestTestClient.ResponseSpec responder(RestTestClient client, UUID postId, String cuerpo) {
		return post(client, BASE + "/posts/{postId}/answers", Map.of("body", cuerpo), postId);
	}

	static UUID respuesta(RestTestClient client, UUID postId) {
		return id(responder(client, postId, "Probá con una lista enlazada.").expectStatus().isCreated());
	}

	static RestTestClient.ResponseSpec comentarPublicacion(RestTestClient client, UUID postId, String cuerpo) {
		return post(client, BASE + "/posts/{postId}/comments", Map.of("body", cuerpo), postId);
	}

	static RestTestClient.ResponseSpec comentarRespuesta(RestTestClient client, UUID answerId, String cuerpo) {
		return post(client, BASE + "/answers/{answerId}/comments", Map.of("body", cuerpo), answerId);
	}

	static RestTestClient.ResponseSpec votarPublicacion(RestTestClient client, UUID postId, Object valor) {
		return put(client, BASE + "/posts/{postId}/vote", mapa("value", valor), postId);
	}

	static RestTestClient.ResponseSpec votarRespuesta(RestTestClient client, UUID answerId, Object valor) {
		return put(client, BASE + "/answers/{answerId}/vote", mapa("value", valor), answerId);
	}

	static RestTestClient.ResponseSpec aceptar(RestTestClient client, UUID answerId) {
		return post(client, BASE + "/answers/{answerId}/accept", Map.of(), answerId);
	}

	static RestTestClient.ResponseSpec hilo(RestTestClient client, UUID postId) {
		return get(client, BASE + "/posts/{postId}", postId);
	}

	static RestTestClient.ResponseSpec respuestas(RestTestClient client, UUID postId) {
		return get(client, BASE + "/posts/{postId}/answers", postId);
	}

	/** El listado de la cohorte; {@code consulta} es lo que va después del {@code ?} (puede ser vacío). */
	static RestTestClient.ResponseSpec listado(RestTestClient client, UUID cohortId, String consulta) {
		return client.get().uri(BASE + "/cohorts/{cohortId}/posts?" + consulta, cohortId).exchange();
	}

	static RestTestClient.ResponseSpec editar(RestTestClient client, String path, Object cambios, Object... vars) {
		return client.patch().uri(path, vars).contentType(MediaType.APPLICATION_JSON).body(cambios).exchange();
	}

	static RestTestClient.ResponseSpec borrar(RestTestClient client, String path, Object... vars) {
		return client.delete().uri(path, vars).exchange();
	}

	// --- Moderación, sello docente y reportes ---

	static RestTestClient.ResponseSpec moderar(RestTestClient client, String tipo, UUID id, String accion, String motivo) {
		return post(client, BASE + "/" + tipo + "/{id}/moderation", mapa("action", accion, "reason", motivo), id);
	}

	static RestTestClient.ResponseSpec ocultar(RestTestClient client, String tipo, UUID id) {
		return moderar(client, tipo, id, "HIDE", "No va en el foro");
	}

	static RestTestClient.ResponseSpec validar(RestTestClient client, String tipo, UUID id) {
		return post(client, BASE + "/" + tipo + "/{id}/validation", Map.of(), id);
	}

	static RestTestClient.ResponseSpec quitarSello(RestTestClient client, String tipo, UUID id) {
		return client.delete().uri(BASE + "/" + tipo + "/{id}/validation", id).exchange();
	}

	static RestTestClient.ResponseSpec reportar(RestTestClient client, String tipo, UUID id, String motivo,
			String descripcion) {
		return post(client, BASE + "/" + tipo + "/{id}/reports", mapa("reason", motivo, "description", descripcion), id);
	}

	/** Un reporte de SPAM sin descripción: el id. */
	static UUID reporte(RestTestClient client, String tipo, UUID id) {
		return id(reportar(client, tipo, id, "SPAM", null).expectStatus().isCreated());
	}

	static RestTestClient.ResponseSpec reportes(RestTestClient client, UUID cohortId, String consulta) {
		return client.get().uri(BASE + "/cohorts/{cohortId}/reports?" + consulta, cohortId).exchange();
	}

	static RestTestClient.ResponseSpec resolver(RestTestClient client, UUID reportId, String estado, String notas) {
		return post(client, BASE + "/reports/{reportId}/resolve", mapa("status", estado, "notes", notas), reportId);
	}

	static RestTestClient.ResponseSpec registro(RestTestClient client, UUID cohortId, String consulta) {
		return client.get().uri(BASE + "/cohorts/{cohortId}/moderation-actions?" + consulta, cohortId).exchange();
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
