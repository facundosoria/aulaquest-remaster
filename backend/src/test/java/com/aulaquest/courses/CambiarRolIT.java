package com.aulaquest.courses;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Cambiar el rol de una cuenta, y lo que las cohortes le atan. */
@IntegrationTest
class CambiarRolIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	CambiarRolIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void cambiar_el_rol_cierra_las_sesiones_y_los_permisos_anteriores_no_sirven() {
		TestOrganization escuela = organizations.create();
		TestUser gestor = escuela.user(Role.GESTOR);
		TestSession session = escuela.signIn(Role.GESTOR);
		RestTestClient before = http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();
		before.get().uri("/api/v1/accounts").exchange().expectStatus().isOk();

		role(escuela.as(Role.ADMIN), gestor.id(), "PROFESSOR").expectStatus().isOk().expectBody()
				.jsonPath("$.role").isEqualTo("PROFESSOR").jsonPath("$.status").isEqualTo("ACTIVE");

		before.get().uri("/api/v1/accounts").exchange().expectStatus().isUnauthorized();
		http.post().uri("/api/v1/auth/refresh").cookie(TestSession.REFRESH_COOKIE, session.refreshToken()).exchange()
				.expectStatus().isUnauthorized();
		TestSession after = TestOrganization.sessionIn(escuela.login(gestor.email(), gestor.password())
				.expectStatus().isOk().returnResult(Void.class));
		http.get().uri("/api/v1/accounts").cookie(TestSession.ACCESS_COOKIE, after.accessToken()).exchange()
				.expectStatus().isForbidden();
		assertThat(changes(gestor.id())).containsExactly(Map.of("actor_id", escuela.user(Role.ADMIN).id(), "action",
				"ROLE_CHANGED", "previous_value", "GESTOR", "new_value", "PROFESSOR"));

		// El mismo rol no cambia nada ni cierra la sesión.
		role(escuela.as(Role.ADMIN), gestor.id(), "PROFESSOR").expectStatus().isOk();
		http.get().uri("/api/v1/auth/me").cookie(TestSession.ACCESS_COOKIE, after.accessToken()).exchange()
				.expectStatus().isOk();
		assertThat(changes(gestor.id())).hasSize(1);
	}

	@Test
	void el_gestor_solo_mueve_entre_docente_y_gestor_y_nadie_cambia_el_suyo() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		RestTestClient gestor = escuela.as(Role.GESTOR);
		UUID docente = escuela.user(Role.PROFESSOR).id();

		for (String role : List.of("ADMIN", "STUDENT")) {
			expectType(role(gestor, docente, role), 403, "forbidden");
		}
		for (Role target : List.of(Role.ADMIN, Role.STUDENT)) {
			expectType(role(gestor, escuela.user(target).id(), "PROFESSOR"), 403, "forbidden");
		}
		expectType(role(gestor, escuela.user(Role.GESTOR).id(), "PROFESSOR"), 409, "conflict");
		expectType(role(escuela.as(Role.ADMIN), escuela.user(Role.ADMIN).id(), "GESTOR"), 409, "conflict");
		expectType(role(escuela.as(Role.PROFESSOR), escuela.user(Role.GESTOR).id(), "PROFESSOR"), 403, "forbidden");
		expectType(role(escuela.as(Role.ADMIN), otra.user(Role.PROFESSOR).id(), "GESTOR"), 404, "not-found");
		expectType(role(escuela.as(Role.ADMIN), docente, "professor"), 400, "validation-error");

		role(gestor, docente, "GESTOR").expectStatus().isOk();
		role(gestor, docente, "PROFESSOR").expectStatus().isOk();
	}

	@Test
	void un_alumno_sin_curso_queda_activo_y_una_cuenta_sin_activar_o_de_baja_no_cambia() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		UUID alumno = escuela.user(Role.STUDENT).id();
		jdbc.update("update identity_account set status = 'PENDING_COURSE' where id = ?", alumno);

		role(admin, alumno, "PROFESSOR").expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("ACTIVE");

		for (String status : List.of("PENDING_EMAIL", "DEACTIVATED")) {
			jdbc.update("update identity_account set status = ?, deactivated_at = case when ? = 'DEACTIVATED' "
					+ "then now() end where id = ?", status, status, alumno);
			expectType(role(admin, alumno, "STUDENT"), 409, "conflict");
		}
	}

	@Test
	void quien_da_una_cohorte_o_esta_inscripto_no_cambia_de_rol() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID professor = escuela.user(Role.PROFESSOR).id();
		UUID student = escuela.user(Role.STUDENT).id();
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		UUID enrollment = id(enroll(escuela.as(Role.STUDENT), cohort.code()).expectStatus().isCreated());

		expectType(role(admin, professor, "GESTOR"), 409, "conflict");
		expectType(role(admin, student, "PROFESSOR"), 409, "conflict");
		post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		expectType(role(admin, student, "PROFESSOR"), 409, "conflict");
		assertThat(jdbc.queryForList("select role from identity_account where id in (?, ?) order by role", String.class,
				professor, student)).containsExactly("PROFESSOR", "STUDENT");
		assertThat(changes(student)).isEmpty();

		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "Se va"), enrollment).expectStatus().isOk();
		role(admin, student, "PROFESSOR").expectStatus().isOk();
		// Archivada la cohorte, ya no ata a quien la daba.
		jdbc.update("update courses_cohort set status = 'ARCHIVED' where id = ?", cohort.id());
		role(admin, professor, "GESTOR").expectStatus().isOk();
	}

	@Test
	void inscribirse_a_la_vez_que_le_cambian_el_rol_no_deja_la_inscripcion() throws Exception {
		TestOrganization escuela = organizations.create();
		UUID student = escuela.user(Role.STUDENT).id();
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, escuela.as(Role.PROFESSOR));
		RestTestClient alumno = escuela.as(Role.STUDENT);

		int status = whileChangingRole(student, "PROFESSOR", () -> statusOf(enroll(alumno, cohort.code())));

		assertThat(status).isEqualTo(409);
		assertThat(jdbc.queryForObject("select count(*) from courses_enrollment where account_id = ?", Integer.class,
				student)).isZero();
	}

	/** El retiro libera el rol; deshacerlo no puede volver a inscribir a quien ya no es alumno. */
	@Test
	void no_se_deshace_el_retiro_de_quien_dejo_de_ser_alumno_tampoco_a_la_vez() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID student = escuela.user(Role.STUDENT).id();
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		UUID enrollment = id(enroll(escuela.as(Role.STUDENT), cohort.code()).expectStatus().isCreated());
		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "Se va"), enrollment).expectStatus().isOk();

		int status = whileChangingRole(student, "PROFESSOR",
				() -> statusOf(post(docente, "/enrollments/{id}/reactivate", Map.of(), enrollment)));

		assertThat(status).isEqualTo(409);
		expectType(post(docente, "/enrollments/{id}/reactivate", Map.of(), enrollment), 409, "conflict");
		assertThat(jdbc.queryForObject("select active from courses_enrollment where id = ?", Boolean.class, enrollment))
				.isFalse();
	}

	@Test
	void asignar_un_docente_a_la_vez_que_pasa_a_alumno_no_lo_asigna() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		UUID cohort = cursos.cohorte(escuela, escuela.as(Role.PROFESSOR),
				materia(escuela.as(Role.PROFESSOR), "Materia"));
		UUID other = cursos.cuenta(escuela, Role.PROFESSOR, "Otro").id();

		int status = whileChangingRole(other, "STUDENT", () -> statusOf(post(admin, "/cohorts/{id}/professors",
				Map.of("accountId", other, "role", "PROFESSOR"), cohort)));

		assertThat(status).isEqualTo(400);
		assertThat(jdbc.queryForObject("select count(*) from courses_cohort_professor where account_id = ?",
				Integer.class, other)).isZero();
	}

	/** Deja el cambio de rol sin confirmar, larga el pedido, espera a que quede frenado y confirma. */
	private int whileChangingRole(UUID account, String role, Supplier<Integer> request) throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(2);
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		try {
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.update("update identity_account set role = ? where id = ?", role, account);
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> response = threads.submit(request::get);
			for (int i = 0; i < 200 && !response.isDone() && jdbc.queryForObject("select count(*) from pg_stat_activity "
					+ "where datname = current_database() and wait_event_type = 'Lock' and query ilike '%identity%'",
					Integer.class) == 0; i++) {
				Thread.sleep(25);
			}
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);
			return response.get(20, TimeUnit.SECONDS);
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	private List<Map<String, Object>> changes(UUID account) {
		return jdbc.queryForList("select actor_id, action, previous_value, new_value from identity_account_change "
				+ "where account_id = ?", account);
	}

	private static RestTestClient.ResponseSpec role(RestTestClient client, UUID account, String role) {
		return client.put().uri("/api/v1/accounts/{id}/role", account).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("role", role)).exchange();
	}

	private static RestTestClient.ResponseSpec enroll(RestTestClient client, String code) {
		return post(client, "/enrollments", Map.of("invitationCode", code, "studentNumber", "1"));
	}

	private static int statusOf(RestTestClient.ResponseSpec response) {
		return response.returnResult(Void.class).getStatus().value();
	}

	private static void expectType(RestTestClient.ResponseSpec response, int status, String type) {
		response.expectStatus().isEqualTo(status).expectBody().jsonPath("$.type").isEqualTo(PROBLEM + type);
	}
}
