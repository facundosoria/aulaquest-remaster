package com.aulaquest.courses;

import java.time.Instant;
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
import java.util.function.Supplier;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.domain.Enrollment;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.Enrollments;
import com.aulaquest.courses.spi.event.StudentEnrolled;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Deshacer un retiro. Criterios 21 a 25. */
@IntegrationTest
class ReinscripcionIT {

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final CohortesIT.Oyente oyente;
	private final JdbcTemplate jdbc;
	private final Cohorts cohorts;
	private final Enrollments enrollments;
	private final TransactionTemplate transaction;

	@Autowired
	ReinscripcionIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, CohortesIT.Oyente oyente, JdbcTemplate jdbc, Cohorts cohorts, Enrollments enrollments,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.oyente = oyente;
		this.jdbc = jdbc;
		this.cohorts = cohorts;
		this.enrollments = enrollments;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 21. */
	@Test
	void la_validada_vuelve_con_lo_que_tenia_y_se_anuncia() {
		Curso curso = curso();
		UUID inscripcion = validada(curso, curso.alumno(), "123");
		curso.docente().put().uri(Cursos.BASE + "/cohorts/{id}/final-statuses", curso.id())
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.body(Map.of("items", List.of(Map.of("enrollmentId", inscripcion, "status", "REGULAR")))).exchange()
				.expectStatus().isOk();
		retirar(curso, inscripcion);
		assertThat(listadas(curso, "")).isEmpty();
		assertThat(listadas(curso, "?withdrawn=true")).containsExactly(inscripcion.toString());
		assertThat(listadas(curso, "?withdrawn=true&status=PENDING")).isEmpty();
		assertThat(listadas(curso, "?withdrawn=true&status=VALIDATED")).containsExactly(inscripcion.toString());

		reinscribir(curso.docente(), inscripcion).expectStatus().isOk().expectBody()
				.jsonPath("$.active").isEqualTo(true).jsonPath("$.status").isEqualTo("VALIDATED")
				.jsonPath("$.studentNumber").isEqualTo("123").jsonPath("$.finalStatus").isEqualTo("REGULAR");

		assertThat(listadas(curso, "")).containsExactly(inscripcion.toString());
		assertThat(listadas(curso, "?withdrawn=true")).isEmpty();
		get(curso.alumno(), "/cohorts/{id}", curso.id()).expectStatus().isOk().expectBody()
				.jsonPath("$.myRole").isEqualTo("STUDENT");
		assertThat(anuncios(curso)).hasSize(2).allSatisfy(e -> assertThat(e.enrollmentId()).isEqualTo(inscripcion));
		assertThat(retiros(inscripcion)).isEqualTo(1);

		// Se puede retirar de nuevo y volver: cada retiro deja su registro.
		retirar(curso, inscripcion);
		reinscribir(curso.docente(), inscripcion).expectStatus().isOk();
		assertThat(retiros(inscripcion)).isEqualTo(2);
	}

	/** Criterio 22. */
	@Test
	void la_pendiente_vuelve_pendiente_sin_anunciarse_y_el_periodo_no_se_mira() {
		Curso curso = curso();
		UUID inscripcion = id(inscribir(curso.alumno(), curso.code(), "9").expectStatus().isCreated());
		retirar(curso, inscripcion);
		curso.docente().patch().uri(Cursos.BASE + "/cohorts/{id}", curso.id())
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.body(Map.of("enrollmentDeadline", cursos.hoy(curso.escuela()).minusDays(1).toString())).exchange()
				.expectStatus().isOk();

		reinscribir(curso.docente(), inscripcion).expectStatus().isOk().expectBody()
				.jsonPath("$.active").isEqualTo(true).jsonPath("$.status").isEqualTo("PENDING");

		assertThat(anuncios(curso)).isEmpty();
	}

	/** Criterio 23: los mismos que pueden retirar. */
	@Test
	void reinscribe_quien_puede_retirar() {
		Curso curso = curso();
		UUID inscripcion = validada(curso, curso.alumno(), "1");
		retirar(curso, inscripcion);
		Cursos.Cuenta lector = cursos.cuenta(curso.escuela(), Role.PROFESSOR, "Lector");
		sumar(curso, lector.id(), "PROFESSOR_READ_ONLY");
		RestTestClient ajeno = cursos.cuenta(curso.escuela(), Role.PROFESSOR, "Ajeno").client();

		for (RestTestClient client : List.of(lector.client(), ajeno, curso.escuela().as(Role.GESTOR), curso.alumno())) {
			reinscribir(client, inscripcion).expectStatus().isForbidden();
		}
		reinscribir(organizations.create().as(Role.ADMIN), inscripcion).expectStatus().isNotFound();
		reinscribir(curso.docente(), UUID.randomUUID()).expectStatus().isNotFound();

		Cursos.Cuenta gestor = cursos.cuenta(curso.escuela(), Role.GESTOR, "Gestora");
		sumar(curso, gestor.id(), "GESTOR");
		reinscribir(gestor.client(), inscripcion).expectStatus().isOk();
		retirar(curso, inscripcion);
		reinscribir(curso.escuela().as(Role.ADMIN), inscripcion).expectStatus().isOk();
	}

	/** Criterio 24: activa, otra inscripción de la cuenta, legajo de otro, sin lugar y archivada. */
	@Test
	void no_vuelve_si_ya_esta_activa_si_perdio_su_lugar_o_si_la_cohorte_se_archivo() {
		Curso curso = curso();
		UUID primera = validada(curso, curso.alumno(), "1");
		conflicto(reinscribir(curso.docente(), primera), "conflict");
		retirar(curso, primera);

		// El alumno se inscribió de nuevo con el código.
		UUID segunda = id(inscribir(curso.alumno(), curso.code(), "2").expectStatus().isCreated());
		rechazo(reinscribir(curso.docente(), primera), "El alumno ya tiene otra inscripción en esta cohorte.");
		retirar(curso, segunda);

		// El legajo lo tomó otro.
		RestTestClient otro = cursos.cuenta(curso.escuela(), Role.STUDENT, "Otro").client();
		UUID deOtro = id(inscribir(otro, curso.code(), "1").expectStatus().isCreated());
		rechazo(reinscribir(curso.docente(), primera), "Ese legajo ya lo usa otro alumno de esta cohorte.");

		// Sin lugar.
		curso.docente().patch().uri(Cursos.BASE + "/cohorts/{id}", curso.id())
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(Map.of("maxStudents", 1))
				.exchange().expectStatus().isOk();
		reinscribir(curso.docente(), segunda).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "cohort-not-open").jsonPath("$.reason").isEqualTo("FULL");

		// Archivada.
		retirar(curso, deOtro);
		post(curso.docente(), "/cohorts/{id}/archive", Map.of(), curso.id()).expectStatus().isOk();
		conflicto(reinscribir(curso.docente(), primera), "conflict");
		assertThat(activa(primera)).isFalse();
		assertThat(anuncios(curso)).hasSize(1);
	}

	/** Criterio 25: dos a la vez. */
	@Test
	void reinscribir_dos_veces_a_la_vez_pasa_una_y_se_anuncia_una() throws Exception {
		Curso curso = curso();
		UUID inscripcion = validada(curso, curso.alumno(), "1");
		retirar(curso, inscripcion);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> una = hilos.submit(() -> estado(reinscribir(curso.docente(), inscripcion)));
			Future<Integer> otra = hilos.submit(() -> estado(reinscribir(curso.docente(), inscripcion)));
			assertThat(List.of(una.get(10, TimeUnit.SECONDS), otra.get(10, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(200, 409);
		} finally {
			hilos.shutdownNow();
		}
		assertThat(anuncios(curso)).hasSize(2);
	}

	/** Criterio 25: retirar espera a la reinscripción que está en curso y retira lo que ella dejó. */
	@Test
	void retirar_a_la_vez_que_reinscriben_espera_y_retira() throws Exception {
		Curso curso = curso();
		UUID inscripcion = validada(curso, curso.alumno(), "1");
		retirar(curso, inscripcion);

		int estado = conLaCohorteTomada(curso, () -> {
			Enrollment locked = enrollments.findById(inscripcion).orElseThrow();
			locked.reactivate(curso.escuela().user(Role.PROFESSOR).id(), Instant.now());
			enrollments.saveAndFlush(locked);
		}, () -> estado(post(curso.docente(), "/enrollments/{id}/withdraw", Map.of("reason", "otra vez"), inscripcion)));

		assertThat(estado).isEqualTo(200);
		assertThat(activa(inscripcion)).isFalse();
	}

	/** Criterio 25: reinscribir espera al retiro que está en curso. */
	@Test
	void reinscribir_a_la_vez_que_retiran_espera_y_reinscribe() throws Exception {
		Curso curso = curso();
		UUID inscripcion = validada(curso, curso.alumno(), "1");

		int estado = conLaCohorteTomada(curso, () -> {
			Enrollment locked = enrollments.findById(inscripcion).orElseThrow();
			locked.withdraw("baja", curso.escuela().user(Role.PROFESSOR).id(), Instant.now());
			enrollments.saveAndFlush(locked);
		}, () -> estado(reinscribir(curso.docente(), inscripcion)));

		assertThat(estado).isEqualTo(200);
		assertThat(activa(inscripcion)).isTrue();
	}

	/** Criterio 25: el último lugar no se lo llevan dos. */
	@Test
	void reinscribir_espera_al_que_toma_el_ultimo_lugar() throws Exception {
		Curso curso = curso();
		UUID inscripcion = validada(curso, curso.alumno(), "1");
		retirar(curso, inscripcion);
		curso.docente().patch().uri(Cursos.BASE + "/cohorts/{id}", curso.id())
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(Map.of("maxStudents", 1))
				.exchange().expectStatus().isOk();
		UUID otro = cursos.cuenta(curso.escuela(), Role.STUDENT, "Otro").id();

		int estado = conLaCohorteTomada(curso,
				() -> enrollments.saveAndFlush(Enrollment.pending(curso.id(), otro, "2", Instant.now())),
				() -> estado(reinscribir(curso.docente(), inscripcion)));

		assertThat(estado).isEqualTo(409);
		assertThat(activa(inscripcion)).isFalse();
	}

	/**
	 * Otra transacción toma la cohorte, escribe y no confirma hasta que el pedido termine o pase un segundo
	 * (con el bloqueo, el pedido no puede terminar antes).
	 */
	private int conLaCohorteTomada(Curso curso, Runnable escritura, Supplier<Integer> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CompletableFuture<Integer> respuesta = new CompletableFuture<>();
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> otra = hilos.submit(() -> TenantScope.run(curso.escuela().id(),
					() -> transaction.executeWithoutResult(tx -> {
						cohorts.findForUpdateByIdAndActiveTrue(curso.id()).orElseThrow();
						escritura.run();
						tomada.countDown();
						try {
							respuesta.get(1, TimeUnit.SECONDS);
						} catch (TimeoutException esperado) {
							// El pedido está esperando la fila.
						} catch (Exception e) {
							throw new IllegalStateException(e);
						}
					})));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			hilos.submit(() -> respuesta.complete(pedido.get()));
			otra.get(10, TimeUnit.SECONDS);
			return respuesta.get(10, TimeUnit.SECONDS);
		} finally {
			hilos.shutdownNow();
		}
	}

	private Curso curso() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa activa = cursos.cohorteActiva(escuela, docente);
		return new Curso(escuela, docente, escuela.as(Role.STUDENT), activa.id(), activa.code());
	}

	private record Curso(TestOrganization escuela, RestTestClient docente, RestTestClient alumno, UUID id, String code) {
	}

	private static RestTestClient.ResponseSpec inscribir(RestTestClient alumno, String code, String legajo) {
		return post(alumno, "/enrollments", Map.of("invitationCode", code, "studentNumber", legajo));
	}

	private static UUID validada(Curso curso, RestTestClient alumno, String legajo) {
		UUID enrollment = id(inscribir(alumno, curso.code(), legajo).expectStatus().isCreated());
		post(curso.docente(), "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		return enrollment;
	}

	private static void retirar(Curso curso, UUID enrollment) {
		post(curso.docente(), "/enrollments/{id}/withdraw", Map.of("reason", "baja"), enrollment).expectStatus().isOk();
	}

	private static void sumar(Curso curso, UUID account, String role) {
		post(curso.docente(), "/cohorts/{id}/professors", Map.of("accountId", account, "role", role), curso.id())
				.expectStatus().isCreated();
	}

	private static RestTestClient.ResponseSpec reinscribir(RestTestClient client, UUID enrollment) {
		return post(client, "/enrollments/{id}/reactivate", Map.of(), enrollment);
	}

	private static int estado(RestTestClient.ResponseSpec response) {
		return response.expectBody().returnResult().getStatus().value();
	}

	/** El detalle: sin el control, el índice único también responde 409, pero con otro mensaje. */
	private static void rechazo(RestTestClient.ResponseSpec response, String detail) {
		response.expectStatus().isEqualTo(409).expectBody().jsonPath("$.detail").isEqualTo(detail);
	}

	private static void conflicto(RestTestClient.ResponseSpec response, String type) {
		response.expectStatus().isEqualTo(409).expectBody().jsonPath("$.type").isEqualTo(PROBLEM + type);
	}

	private List<String> listadas(Curso curso, String query) {
		return items(get(curso.docente(), "/cohorts/{id}/enrollments" + query, curso.id()).expectStatus().isOk()).stream()
				.map(e -> (String) e.get("id")).toList();
	}

	private List<StudentEnrolled> anuncios(Curso curso) {
		return oyente.about(curso.id()).stream().filter(StudentEnrolled.class::isInstance)
				.map(StudentEnrolled.class::cast).toList();
	}

	private long retiros(UUID enrollment) {
		return jdbc.queryForObject("select count(*) from courses_enrollment_withdrawal where enrollment_id = ?",
				Long.class, enrollment);
	}

	private boolean activa(UUID enrollment) {
		return jdbc.queryForObject("select active from courses_enrollment where id = ?", Boolean.class, enrollment);
	}
}
