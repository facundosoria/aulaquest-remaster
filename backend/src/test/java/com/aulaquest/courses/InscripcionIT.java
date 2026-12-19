package com.aulaquest.courses;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.spi.event.StudentEnrolled;
import com.aulaquest.courses.spi.event.StudentUnenrolled;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Inscribirse con el código, aprobar, rechazar y retirar. Criterios 10 a 15. */
@IntegrationTest
class InscripcionIT {

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final CohortesIT.Oyente oyente;
	private final JdbcTemplate jdbc;
	private final Cohorts cohorts;
	private final TransactionTemplate transaction;

	@Autowired
	InscripcionIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, CohortesIT.Oyente oyente, JdbcTemplate jdbc, Cohorts cohorts,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.oyente = oyente;
		this.jdbc = jdbc;
		this.cohorts = cohorts;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 10. */
	@Test
	void el_alumno_se_inscribe_con_el_codigo_y_queda_pendiente() {
		TestOrganization escuela = organizations.create();
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, escuela.as(Role.PROFESSOR));
		RestTestClient alumno = escuela.as(Role.STUDENT);

		Map<String, Object> created = body(enroll(alumno, " " + cohort.code().toLowerCase() + " ", " 41234 ")
				.expectStatus().isCreated());

		assertThat(created).containsEntry("cohortId", cohort.id().toString())
				.containsEntry("accountId", escuela.user(Role.STUDENT).id().toString())
				.containsEntry("studentNumber", "41234").containsEntry("status", "PENDING")
				.containsEntry("type", "INVITATION_CODE").containsEntry("active", true);
		assertThat(created.get("finalStatus")).isNull();
		assertThat(mine(alumno)).extracting(e -> e.get("id")).containsExactly(created.get("id"));
		// Pendiente todavía no la cursa: no la ve ni se anuncia.
		get(alumno, "/cohorts/{id}", cohort.id()).expectStatus().isForbidden();
		assertThat(oyente.about(cohort.id())).noneMatch(StudentEnrolled.class::isInstance);
	}

	/** Criterio 11: borrador, fuera del período, sin lugar, y un código que no existe. */
	@Test
	void una_cohorte_que_no_acepta_inscripciones_responde_409_con_el_motivo() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);

		UUID borrador = cursos.cohorte(escuela, docente, materia(docente, "Borrador"));
		docente.put().uri(Cursos.BASE + "/cohorts/{id}/invitation-code", borrador)
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(Map.of("code", "BORRADOR-1"))
				.exchange().expectStatus().isOk();
		notOpen(enroll(alumno, "borrador-1", "1"), "NOT_ACTIVE");

		Map<String, Object> pedido = cursos.nuevaCohorte(escuela, materia(docente, "Tarde"));
		pedido.put("enrollmentStartDate", cursos.hoy(escuela).plusDays(2).toString());
		String cerrada = activate(docente, id(Cursos.crearCohorte(docente, pedido).expectStatus().isCreated()));
		notOpen(enroll(alumno, cerrada, "1"), "CLOSED");

		Map<String, Object> chica = cursos.nuevaCohorte(escuela, materia(docente, "Chica"));
		chica.put("maxStudents", 1);
		String llena = activate(docente, id(Cursos.crearCohorte(docente, chica).expectStatus().isCreated()));
		enroll(cursos.cuenta(escuela, Role.STUDENT, "Primero").client(), llena, "100").expectStatus().isCreated();
		notOpen(enroll(alumno, llena, "1"), "FULL");

		for (String code : List.of("NOEXISTE23", "ñandú", "", "x".repeat(500))) {
			enroll(alumno, code, "1").expectStatus().isNotFound()
					.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "not-found");
		}
		assertThat(mine(alumno)).isEmpty();
	}

	/** El último día del período todavía se puede: el día es el de la organización. */
	@Test
	void el_ultimo_dia_de_inscripcion_todavia_esta_abierto() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Map<String, Object> pedido = cursos.nuevaCohorte(escuela, materia(docente, "Justo"));
		pedido.put("startDate", cursos.hoy(escuela).toString());
		pedido.put("enrollmentStartDate", cursos.hoy(escuela).toString());
		pedido.put("enrollmentDeadline", cursos.hoy(escuela).toString());
		String code = activate(docente, id(Cursos.crearCohorte(docente, pedido).expectStatus().isCreated()));

		enroll(escuela.as(Role.STUDENT), code, "7").expectStatus().isCreated();
	}

	/** Criterio 12, y que un rechazo libera el legajo pero no deja volver a inscribirse. */
	@Test
	void no_se_inscribe_dos_veces_ni_con_el_legajo_de_otro() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		RestTestClient otro = cursos.cuenta(escuela, Role.STUDENT, "Otro").client();

		UUID mia = id(enroll(alumno, cohort.code(), "500").expectStatus().isCreated());
		enroll(alumno, cohort.code(), "501").expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "conflict");
		enroll(otro, cohort.code(), " 500 ").expectStatus().isEqualTo(409);

		post(docente, "/enrollments/{id}/reject", Map.of("reason", "Legajo equivocado"), mia).expectStatus().isOk()
				.expectBody().jsonPath("$.status").isEqualTo("REJECTED");
		assertThat(mine(alumno)).isEmpty();
		enroll(alumno, cohort.code(), "502").expectStatus().isEqualTo(409);
		enroll(otro, cohort.code(), "500").expectStatus().isCreated();
	}

	/** Criterio 13. */
	@Test
	void el_docente_la_aprueba_con_motivo_y_se_anuncia() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID enrollment = id(enroll(alumno, cohort.code(), "123").expectStatus().isCreated());

		for (Map<String, Object> sinMotivo : List.<Map<String, Object>>of(Map.of(), Map.of("reason", "  "),
				Map.of("reason", "x".repeat(501)))) {
			post(docente, "/enrollments/{id}/approve", sinMotivo, enrollment).expectStatus().isBadRequest();
		}
		post(docente, "/enrollments/{id}/approve", Map.of("reason", "Legajo verificado"), enrollment)
				.expectStatus().isOk().expectBody()
				.jsonPath("$.status").isEqualTo("VALIDATED").jsonPath("$.type").isEqualTo("MANUAL_TEACHER")
				.jsonPath("$.decisionReason").isEqualTo("Legajo verificado");
		post(docente, "/enrollments/{id}/approve", Map.of("reason", "otra vez"), enrollment).expectStatus().isEqualTo(409);
		post(docente, "/enrollments/{id}/reject", Map.of("reason", "tarde"), enrollment).expectStatus().isEqualTo(409);

		assertThat(oyente.about(cohort.id())).filteredOn(StudentEnrolled.class::isInstance).singleElement()
				.isInstanceOfSatisfying(StudentEnrolled.class, event -> {
					assertThat(event.organizationId()).isEqualTo(escuela.id());
					assertThat(event.accountId()).isEqualTo(escuela.user(Role.STUDENT).id());
					assertThat(event.enrollmentId()).isEqualTo(enrollment);
				});
		assertThat(mine(alumno)).extracting(e -> e.get("status")).containsExactly("VALIDATED");
		// Ahora la cursa: la ve, sin el código, y la lista.
		get(alumno, "/cohorts/{id}", cohort.id()).expectStatus().isOk().expectBody()
				.jsonPath("$.myRole").isEqualTo("STUDENT").jsonPath("$.invitationCode").doesNotExist();
		assertThat(items(get(alumno, "/cohorts").expectStatus().isOk())).extracting(c -> c.get("id"))
				.containsExactly(cohort.id().toString());
	}

	/** Criterio 14. */
	@Test
	void retirar_una_validada_la_desactiva_deja_registro_y_se_anuncia() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID enrollment = id(enroll(alumno, cohort.code(), "123").expectStatus().isCreated());
		post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();

		post(docente, "/enrollments/{id}/withdraw", Map.of(), enrollment).expectStatus().isBadRequest();
		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "Dejó de venir"), enrollment).expectStatus().isOk()
				.expectBody().jsonPath("$.active").isEqualTo(false).jsonPath("$.status").isEqualTo("VALIDATED");
		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "otra vez"), enrollment).expectStatus().isEqualTo(409);

		Map<String, Object> record = jdbc.queryForMap(
				"select reason, withdrawn_by from courses_enrollment_withdrawal where enrollment_id = ?", enrollment);
		assertThat(record).containsEntry("reason", "Dejó de venir")
				.containsEntry("withdrawn_by", escuela.user(Role.PROFESSOR).id());
		assertThat(oyente.about(cohort.id())).filteredOn(StudentUnenrolled.class::isInstance).singleElement()
				.isInstanceOfSatisfying(StudentUnenrolled.class, event -> {
					assertThat(event.accountId()).isEqualTo(escuela.user(Role.STUDENT).id());
					assertThat(event.enrollmentId()).isEqualTo(enrollment);
				});
		assertThat(mine(alumno)).isEmpty();
		assertThat(items(get(docente, "/cohorts/{id}/enrollments", cohort.id()).expectStatus().isOk())).isEmpty();
		get(alumno, "/cohorts/{id}", cohort.id()).expectStatus().isForbidden();
		// Retirado, se puede inscribir de nuevo (y queda pendiente).
		enroll(alumno, cohort.code(), "123").expectStatus().isCreated();
	}

	/** Retirar una pendiente no se anuncia: nunca cursó. */
	@Test
	void retirar_una_pendiente_no_se_anuncia() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		UUID enrollment = id(enroll(escuela.as(Role.STUDENT), cohort.code(), "9").expectStatus().isCreated());

		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "Se equivocó de cohorte"), enrollment)
				.expectStatus().isOk();

		assertThat(oyente.about(cohort.id())).noneMatch(StudentUnenrolled.class::isInstance);
	}

	/** Criterio 15, y quién ve las inscripciones de una cohorte. */
	@Test
	void el_docente_de_solo_lectura_ve_pero_no_resuelve() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		Cursos.Cuenta lector = cursos.cuenta(escuela, Role.PROFESSOR, "Lector");
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", lector.id(), "role", "PROFESSOR_READ_ONLY"),
				cohort.id()).expectStatus().isCreated();
		UUID pendiente = id(enroll(escuela.as(Role.STUDENT), cohort.code(), "1").expectStatus().isCreated());
		UUID otra = id(enroll(cursos.cuenta(escuela, Role.STUDENT, "Dos").client(), cohort.code(), "2")
				.expectStatus().isCreated());
		post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), otra).expectStatus().isOk();

		assertThat(items(get(lector.client(), "/cohorts/{id}/enrollments", cohort.id()).expectStatus().isOk()))
				.extracting(e -> e.get("id")).containsExactly(pendiente.toString(), otra.toString());
		assertThat(items(get(lector.client(), "/cohorts/{id}/enrollments?status=PENDING", cohort.id())
				.expectStatus().isOk())).extracting(e -> e.get("id")).containsExactly(pendiente.toString());
		post(lector.client(), "/enrollments/{id}/approve", Map.of("reason", "no"), pendiente).expectStatus().isForbidden();
		post(lector.client(), "/enrollments/{id}/reject", Map.of("reason", "no"), pendiente).expectStatus().isForbidden();
		post(lector.client(), "/enrollments/{id}/withdraw", Map.of("reason", "no"), otra).expectStatus().isForbidden();

		// Sin papel no las ve ni las resuelve, tampoco el gestor de la organización.
		RestTestClient ajeno = cursos.cuenta(escuela, Role.PROFESSOR, "Ajeno").client();
		get(ajeno, "/cohorts/{id}/enrollments", cohort.id()).expectStatus().isForbidden();
		post(ajeno, "/enrollments/{id}/approve", Map.of("reason", "no"), pendiente).expectStatus().isForbidden();
		RestTestClient gestor = escuela.as(Role.GESTOR);
		get(gestor, "/cohorts/{id}/enrollments", cohort.id()).expectStatus().isForbidden();
		post(gestor, "/enrollments/{id}/approve", Map.of("reason", "no"), pendiente).expectStatus().isForbidden();
		post(gestor, "/enrollments/{id}/withdraw", Map.of("reason", "no"), otra).expectStatus().isForbidden();
		// El alumno no ve las de la cohorte ni resuelve la suya.
		get(escuela.as(Role.STUDENT), "/cohorts/{id}/enrollments", cohort.id()).expectStatus().isForbidden();
		post(escuela.as(Role.STUDENT), "/enrollments/{id}/approve", Map.of("reason", "yo"), pendiente)
				.expectStatus().isForbidden();
		// Y el docente no se inscribe.
		enroll(docente, cohort.code(), "3").expectStatus().isForbidden();
		// El administrador las ve y las resuelve sin papel, como en el sistema viejo (revisión de courses, H4).
		RestTestClient admin = escuela.as(Role.ADMIN);
		get(admin, "/cohorts/{id}/enrollments", cohort.id()).expectStatus().isOk();
		post(admin, "/enrollments/{id}/approve", Map.of("reason", "Verificado por la dirección"), pendiente)
				.expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("VALIDATED");
		post(admin, "/enrollments/{id}/withdraw", Map.of("reason", "Pidió la baja"), otra)
				.expectStatus().isOk().expectBody().jsonPath("$.active").isEqualTo(false);
	}

	/**
	 * Revisión de courses, H2: retirar bloquea la cohorte, como archivar. Con la cohorte tomada por un
	 * archivo que todavía no terminó, el retiro espera; al terminar, responde 409. Sin el bloqueo, leía
	 * la cohorte activa, retiraba y quedaba una cohorte archivada con un alumno retirado después.
	 */
	@Test
	void retirar_espera_al_archivo_y_con_la_cohorte_archivada_responde_409() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		UUID enrollment = id(enroll(escuela.as(Role.STUDENT), cohort.code(), "1").expectStatus().isCreated());
		post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		CountDownLatch tomada = new CountDownLatch(1);
		CompletableFuture<Integer> retiro = new CompletableFuture<>();
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			// El archivo: toma la fila de la cohorte, la archiva y no confirma hasta que el retiro termine o
			// pase un segundo (con el bloqueo, el retiro no puede terminar antes).
			Future<?> archivo = hilos.submit(() -> TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> {
				Cohort locked = cohorts.findForUpdateByIdAndActiveTrue(cohort.id()).orElseThrow();
				locked.archive(escuela.user(Role.PROFESSOR).id(), Instant.now());
				cohorts.saveAndFlush(locked);
				tomada.countDown();
				try {
					retiro.get(1, TimeUnit.SECONDS);
				} catch (TimeoutException esperado) {
					// El retiro está esperando la fila: se confirma el archivo.
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			})));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			hilos.submit(() -> retiro.complete(post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "Se fue"),
					enrollment).expectBody().returnResult().getStatus().value()));

			archivo.get(10, TimeUnit.SECONDS);
			assertThat(retiro.get(10, TimeUnit.SECONDS)).isEqualTo(409);
		} finally {
			hilos.shutdownNow();
		}
		assertThat(jdbc.queryForObject("select count(*) from courses_enrollment_withdrawal where enrollment_id = ?",
				Long.class, enrollment)).isZero();
		assertThat(jdbc.queryForObject("select active from courses_enrollment where id = ?", Boolean.class, enrollment))
				.isTrue();
		assertThat(oyente.about(cohort.id())).noneMatch(StudentUnenrolled.class::isInstance);
	}

	private static RestTestClient.ResponseSpec enroll(RestTestClient client, String code, String studentNumber) {
		Map<String, Object> body = new HashMap<>();
		body.put("invitationCode", code);
		body.put("studentNumber", studentNumber);
		return post(client, "/enrollments", body);
	}

	private static String activate(RestTestClient client, UUID cohort) {
		return (String) body(post(client, "/cohorts/{id}/activate", Map.of(), cohort).expectStatus().isOk())
				.get("invitationCode");
	}

	private static void notOpen(RestTestClient.ResponseSpec response, String reason) {
		response.expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "cohort-not-open").jsonPath("$.reason").isEqualTo(reason);
	}

	private static List<Map<String, Object>> mine(RestTestClient client) {
		return get(client, "/enrollments/me").expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody();
	}
}
