package com.aulaquest.courses;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.StaffMember;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Quien daba una cohorte y hoy es alumno: su papel no cuenta, y vuelve si vuelve a ser docente. */
@IntegrationTest
class ExDocenteIT {

	private static final String CHAT_ROOM = "/api/v1/chat/cohorts/{cohortId}/room";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final CohortMemberships memberships;
	private final JdbcTemplate jdbc;

	@Autowired
	ExDocenteIT(RestTestClient http, TestOrganizations organizations, CohortMemberships memberships, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.memberships = memberships;
		this.jdbc = jdbc;
	}

	@Test
	void el_papel_de_quien_hoy_es_alumno_no_cuenta_en_ningun_lado_y_vuelve_con_su_rol() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID ex = escuela.user(Role.PROFESSOR).id();
		UUID gestor = escuela.user(Role.GESTOR).id();
		Cursos.Activa compartida = activar(docente);
		post(docente, "/cohorts/{id}/professors", Map.of("accountId", gestor, "role", "GESTOR"), compartida.id())
				.expectStatus().isCreated();
		// Otra que daba solo él: queda sin nadie que la dé.
		Cursos.Activa sola = activar(docente);
		for (Cursos.Activa cohort : List.of(compartida, sola)) {
			docente.get().uri(CHAT_ROOM, cohort.id()).exchange().expectStatus().isOk();
			post(docente, "/cohorts/{id}/archive", Map.of(), cohort.id()).expectStatus().isOk();
		}

		role(escuela, ex, "STUDENT");
		RestTestClient alumno = signIn(escuela, Role.PROFESSOR);
		for (Cursos.Activa cohort : List.of(compartida, sola)) {
			get(alumno, "/cohorts/{id}", cohort.id()).expectStatus().isForbidden();
			get(alumno, "/cohorts/{id}/professors", cohort.id()).expectStatus().isForbidden();
			alumno.get().uri(CHAT_ROOM, cohort.id()).exchange().expectStatus().isForbidden();
		}
		assertThat(items(get(alumno, "/cohorts").expectStatus().isOk())).isEmpty();
		assertThat(items(alumno.get().uri("/api/v1/chat/rooms").exchange().expectStatus().isOk())).isEmpty();
		in(escuela, () -> {
			assertThat(memberships.staffRole(compartida.id(), ex)).isEmpty();
			assertThat(memberships.cohortsWhereStaff(ex)).isEmpty();
			assertThat(memberships.staff(compartida.id())).containsExactly(new StaffMember(gestor, StaffRole.GESTOR));
			assertThat(memberships.staff(sola.id())).isEmpty();
		});
		// La cohorte sin nadie que la dé se sigue viendo.
		RestTestClient admin = escuela.as(Role.ADMIN);
		get(admin, "/cohorts/{id}", sola.id()).expectStatus().isOk().expectBody().jsonPath("$.status")
				.isEqualTo("ARCHIVED");
		assertThat(professors(admin, sola.id())).isEmpty();
		assertThat(professors(admin, compartida.id())).containsExactly(gestor.toString());

		// La asignación quedó guardada: con su rol de vuelta, recupera su lugar.
		role(escuela, ex, "PROFESSOR");
		RestTestClient devuelta = signIn(escuela, Role.PROFESSOR);
		get(devuelta, "/cohorts/{id}", sola.id()).expectStatus().isOk().expectBody().jsonPath("$.myRole")
				.isEqualTo("PROFESSOR");
		assertThat(items(get(devuelta, "/cohorts").expectStatus().isOk())).hasSize(2);
		devuelta.get().uri(CHAT_ROOM, sola.id()).exchange().expectStatus().isOk();
		assertThat(professors(admin, compartida.id())).containsExactly(ex.toString(), gestor.toString());
		in(escuela, () -> assertThat(memberships.cohortsWhereStaff(ex))
				.containsExactlyInAnyOrder(compartida.id(), sola.id()));
	}

	/** Con una asignación vieja y una inscripción validada en la misma cohorte, es un alumno más. */
	@Test
	void el_alumno_inscripto_que_tiene_una_asignacion_ve_lo_de_un_alumno() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		Cursos.Activa cohort = activar(docente);
		String enrollment = (String) Cursos.body(post(alumno, "/enrollments",
				Map.of("invitationCode", cohort.code(), "studentNumber", "1")).expectStatus().isCreated()).get("id");
		post(docente, "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		// Por la API no se llega: un rol no cambia con una cohorte sin archivar.
		jdbc.update("""
				INSERT INTO courses_cohort_professor (id, organization_id, cohort_id, account_id, role, created_at)
				SELECT gen_random_uuid(), organization_id, id, ?, 'PROFESSOR', now() FROM courses_cohort WHERE id = ?""",
				escuela.user(Role.STUDENT).id(), cohort.id());

		get(alumno, "/cohorts/{id}", cohort.id()).expectStatus().isOk().expectBody().jsonPath("$.myRole")
				.isEqualTo("STUDENT").jsonPath("$.invitationCode").doesNotExist();
		assertThat(items(get(alumno, "/cohorts").expectStatus().isOk())).singleElement()
				.satisfies(c -> assertThat(c).containsEntry("myRole", "STUDENT"));
		alumno.get().uri(CHAT_ROOM, cohort.id()).exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.canModerate").isEqualTo(false).jsonPath("$.canWrite").isEqualTo(true);
	}

	/** El estado de la cuenta no se mira: suspendida o de baja, conserva su lugar como antes. */
	@Test
	void la_cuenta_suspendida_o_de_baja_conserva_su_papel() {
		TestOrganization escuela = organizations.create();
		Cursos.Activa cohort = activar(escuela.as(Role.PROFESSOR));
		UUID docente = escuela.user(Role.PROFESSOR).id();

		for (String status : List.of("SUSPENDED", "DEACTIVATED")) {
			jdbc.update("UPDATE identity_account SET status = ?, deactivated_at = CASE WHEN ? = 'DEACTIVATED' THEN now() END"
					+ " WHERE id = ?", status, status, docente);
			in(escuela, () -> assertThat(memberships.staffRole(cohort.id(), docente)).contains(StaffRole.PROFESSOR));
		}
	}

	private Cursos.Activa activar(RestTestClient docente) {
		UUID materia = materia(docente, "Materia " + UUID.randomUUID());
		java.time.LocalDate start = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(2);
		UUID cohort = Cursos.id(post(docente, "/cohorts", Map.of("courseBaseId", materia, "startDate", start.toString(),
				"endDate", start.plusMonths(4).toString())).expectStatus().isCreated());
		String code = (String) Cursos.body(post(docente, "/cohorts/{id}/activate", Map.of(), cohort).expectStatus()
				.isOk()).get("invitationCode");
		return new Cursos.Activa(cohort, code);
	}

	private static void role(TestOrganization escuela, UUID account, String role) {
		escuela.as(Role.ADMIN).put().uri("/api/v1/accounts/{id}/role", account).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("role", role)).exchange().expectStatus().isOk();
	}

	/** Cambiar el rol cierra las sesiones: hay que entrar de nuevo. */
	private RestTestClient signIn(TestOrganization escuela, Role user) {
		TestUser account = escuela.user(user);
		TestSession session = TestOrganization.sessionIn(
				escuela.login(account.email(), account.password()).expectStatus().isOk().returnResult(Void.class));
		return http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();
	}

	private static List<Object> professors(RestTestClient client, UUID cohort) {
		return get(client, "/cohorts/{id}/professors", cohort).expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody().stream().map(p -> p.get("accountId")).toList();
	}

	private void in(TestOrganization escuela, Runnable assertions) {
		TenantScope.run(escuela.id(), assertions);
	}
}
