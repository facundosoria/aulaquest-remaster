package com.aulaquest.courses;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.application.EnrollmentService;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.spi.CourseValidations;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Validada la inscripción, la cuenta del alumno deja de estar pendiente de curso ({@code PLAN.md} §11 n.º 350). */
@IntegrationTest
class ActivarAlumnoIT {

	private static final String PASSWORD = "una clave elegida por mi";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final EnrollmentService enrollments;
	private final CourseValidations validations;
	private final RowLocks locks;

	@Autowired
	ActivarAlumnoIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, SentMails mails, JdbcTemplate jdbc, PlatformTransactionManager transactions,
			EnrollmentService enrollments, CourseValidations validations, RowLocks locks) {
		this.http = http;
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.enrollments = enrollments;
		this.validations = validations;
		this.locks = locks;
	}

	@Test
	void el_alumno_invitado_queda_activo_al_aprobarlo_sigue_asi_al_retirarlo_y_se_puede_suspender() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		String email = "invitado@" + escuela.slug() + ".test";
		UUID account = id(admin.post().uri("/api/v1/accounts/invitations").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", "STUDENT"))
				.exchange().expectStatus().isCreated());
		http.post().uri("/api/v1/auth/activation").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", mails.lastTokenTo(email), "password", PASSWORD))
				.exchange().expectStatus().isNoContent();
		TestSession session = TestOrganization.sessionIn(
				escuela.login(email, PASSWORD).expectStatus().isOk().returnResult());
		RestTestClient alumno = http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, docente);
		UUID enrollment = enroll(alumno, cohort);
		assertThat(statusSeenBy(admin, account)).isEqualTo("PENDING_COURSE");

		approve(docente, enrollment);
		assertThat(statusSeenBy(admin, account)).isEqualTo("ACTIVE");

		post(docente, "/enrollments/{id}/withdraw", Map.of("reason", "Dejó de venir"), enrollment)
				.expectStatus().isOk();
		assertThat(statusSeenBy(admin, account)).isEqualTo("ACTIVE");

		// Todavía no hay endpoint para suspender: se hace con la regla del dominio.
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(
				tx -> locks.lockAccount(account).ifPresent(Account::suspend)));
		assertThat(statusSeenBy(admin, account)).isEqualTo("SUSPENDED");
		escuela.login(email, PASSWORD).expectStatus().isForbidden();
	}

	@Test
	void una_inscripcion_rechazada_no_activa_la_cuenta() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Cuenta alumno = cursos.cuenta(escuela, Role.STUDENT, "Rechazado");
		UUID enrollment = enroll(alumno.client(), cursos.cohorteActiva(escuela, docente));
		setStatus(alumno.id(), "PENDING_COURSE");

		post(docente, "/enrollments/{id}/reject", Map.of("reason", "Legajo equivocado"), enrollment)
				.expectStatus().isOk();

		assertThat(status(alumno.id())).isEqualTo("PENDING_COURSE");
	}

	@ParameterizedTest
	@ValueSource(strings = {"SUSPENDED", "DEACTIVATED", "PENDING_EMAIL", "ACTIVE"})
	void una_cuenta_en_otro_estado_no_cambia_y_la_inscripcion_se_valida_igual(String status) {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Cuenta alumno = cursos.cuenta(escuela, Role.STUDENT, "Otro");
		UUID enrollment = enroll(alumno.client(), cursos.cohorteActiva(escuela, docente));
		setStatus(alumno.id(), status);
		int version = version(alumno.id());

		approve(docente, enrollment);

		assertThat(status(alumno.id())).isEqualTo(status);
		assertThat(version(alumno.id())).isEqualTo(version);
	}

	@Test
	void si_la_aprobacion_no_se_confirma_la_cuenta_tampoco_cambia() {
		TestOrganization escuela = organizations.create();
		Cursos.Cuenta alumno = cursos.cuenta(escuela, Role.STUDENT, "Vuelta");
		UUID enrollment = enroll(alumno.client(), cursos.cohorteActiva(escuela, escuela.as(Role.PROFESSOR)));
		setStatus(alumno.id(), "PENDING_COURSE");
		AuthenticatedUser docente = new AuthenticatedUser(escuela.user(Role.PROFESSOR).id(), escuela.id(),
				UUID.randomUUID(), "PROFESSOR", Set.of("courses.enrollments.write"), false);

		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> {
			enrollments.approve(docente, enrollment, "ok");
			tx.setRollbackOnly();
		}));

		assertThat(status(alumno.id())).isEqualTo("PENDING_COURSE");
		assertThat(jdbc.queryForObject("select status from courses_enrollment where id = ?", String.class, enrollment))
				.isEqualTo("PENDING");
	}

	/** Las dos llegan a la cuenta con la fila tomada por otro: la segunda ve lo que dejó la primera. */
	@Test
	void dos_cohortes_aprobadas_a_la_vez_activan_una_sola_vez_y_ninguna_falla() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Cuenta alumno = cursos.cuenta(escuela, Role.STUDENT, "Doble");
		UUID first = enroll(alumno.client(), cursos.cohorteActiva(escuela, docente));
		UUID second = enroll(alumno.client(), cursos.cohorteActiva(escuela, docente));
		setStatus(alumno.id(), "PENDING_COURSE");
		int version = version(alumno.id());

		ExecutorService threads = Executors.newFixedThreadPool(3);
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		try {
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("select id from identity_account where id = ? for update", alumno.id());
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<Integer>> approvals = List.of(first, second).stream()
					.map(enrollment -> threads.submit(() -> post(docente, "/enrollments/{id}/approve",
							Map.of("reason", "ok"), enrollment).returnResult(Void.class).getStatus().value()))
					.toList();
			for (int i = 0; i < 200 && waitingForAccount() < 2; i++) {
				Thread.sleep(25);
			}
			assertThat(waitingForAccount()).as("aprobaciones esperando la cuenta").isEqualTo(2);
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);

			for (Future<Integer> approval : approvals) {
				assertThat(approval.get(20, TimeUnit.SECONDS)).isEqualTo(200);
			}
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
		assertThat(status(alumno.id())).isEqualTo("ACTIVE");
		assertThat(version(alumno.id())).isEqualTo(version + 1);
	}

	@Test
	void la_cuenta_de_otra_organizacion_no_cambia() {
		TestOrganization escuela = organizations.create();
		UUID account = escuela.user(Role.STUDENT).id();
		setStatus(account, "PENDING_COURSE");

		TenantScope.run(organizations.create().id(), () -> transaction.executeWithoutResult(
				tx -> validations.studentValidated(account)));

		assertThat(status(account)).isEqualTo("PENDING_COURSE");
	}

	@Test
	void fuera_de_una_transaccion_no_se_puede_llamar() {
		TestOrganization escuela = organizations.create();
		UUID account = escuela.user(Role.STUDENT).id();

		assertThatThrownBy(() -> TenantScope.run(escuela.id(), () -> validations.studentValidated(account)))
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	private static UUID enroll(RestTestClient student, Cursos.Activa cohort) {
		return id(post(student, "/enrollments",
				Map.of("invitationCode", cohort.code(), "studentNumber", "4100")).expectStatus().isCreated());
	}

	private static void approve(RestTestClient professor, UUID enrollment) {
		post(professor, "/enrollments/{id}/approve", Map.of("reason", "Legajo verificado"), enrollment)
				.expectStatus().isOk();
	}

	private static Object statusSeenBy(RestTestClient admin, UUID account) {
		return body(admin.get().uri("/api/v1/accounts/{id}", account).exchange().expectStatus().isOk())
				.get("status");
	}

	private void setStatus(UUID account, String status) {
		jdbc.update("update identity_account set status = ?, deactivated_at = case when ? then now() end where id = ?",
				status, status.equals("DEACTIVATED"), account);
	}

	private String status(UUID account) {
		return jdbc.queryForObject("select status from identity_account where id = ?", String.class, account);
	}

	private int version(UUID account) {
		return jdbc.queryForObject("select version from identity_account where id = ?", Integer.class, account);
	}

	private int waitingForAccount() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike '%identity_account%'", Integer.class);
	}
}
