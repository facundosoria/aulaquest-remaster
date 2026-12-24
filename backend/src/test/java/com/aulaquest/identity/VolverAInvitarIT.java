package com.aulaquest.identity;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Quién puede volver a invitar a mano a alguien dado de baja: lo decide quién hizo la última baja. */
@IntegrationTest
class VolverAInvitarIT {

	private static final String PASSWORD = "una clave nueva y larga";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;

	@Autowired
	VolverAInvitarIT(RestTestClient http, TestOrganizations organizations, SentMails mails, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.jdbc = jdbc;
	}

	@Test
	void a_un_docente_que_dio_de_baja_un_gestor_lo_vuelve_a_invitar_otro_gestor() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		RestTestClient second = newGestor(escuela);
		deactivate(second, PASSWORD, docente.id(), docente.email());

		invite(escuela.as(Role.GESTOR), docente.email(), "PROFESSOR").expectStatus().isCreated();
	}

	@Test
	void a_quien_dio_de_baja_un_administrador_solo_lo_invita_un_administrador() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		for (Role role : new Role[] { Role.PROFESSOR, Role.STUDENT }) {
			TestUser gone = escuela.user(role);
			deactivate(admin, escuela.user(Role.ADMIN).password(), gone.id(), gone.email());
			int before = mails.countTo(gone.email());

			expectRefused(invite(escuela.as(Role.GESTOR), " " + gone.email().toUpperCase(), role.name()));
			assertThatAccounts(escuela, gone.email(), 1);
			assertThat(mails.countTo(gone.email())).isEqualTo(before);
			invite(admin, gone.email(), role.name()).expectStatus().isCreated();
		}
		// La baja es de una organización: el gestor de otra no se entera.
		String email = "docente." + otra.slug() + "@example.com";
		invite(otra.as(Role.GESTOR), email, "PROFESSOR").expectStatus().isCreated();
	}

	@Test
	void sin_saber_quien_la_dio_o_si_ya_no_es_gestor_decide_un_administrador() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		RestTestClient second = newGestor(escuela);
		UUID secondId = jdbc.queryForObject("select id from identity_account where organization_id = ? "
				+ "and email = ?", UUID.class, escuela.id(), secondEmail(escuela));
		deactivate(second, PASSWORD, docente.id(), docente.email());

		escuela.as(Role.ADMIN).put().uri("/api/v1/accounts/{id}/role", secondId)
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("role", "PROFESSOR"))
				.exchange().expectStatus().isOk();
		expectRefused(invite(escuela.as(Role.GESTOR), docente.email(), "PROFESSOR"));

		// Como la deja un comando del servidor: sin actor.
		jdbc.update("update identity_account_change set actor_id = null where account_id = ?", docente.id());
		expectRefused(invite(escuela.as(Role.GESTOR), docente.email(), "PROFESSOR"));
		invite(escuela.as(Role.ADMIN), docente.email(), "PROFESSOR").expectStatus().isCreated();
	}

	@Test
	void vale_la_ultima_baja_y_anular_una_invitacion_no_es_una_baja() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient gestor = escuela.as(Role.GESTOR);
		TestUser docente = escuela.user(Role.PROFESSOR);

		String cancelled = "anulada." + escuela.slug() + "@example.com";
		invite(admin, cancelled, "PROFESSOR").expectStatus().isCreated();
		cancel(admin, escuela, cancelled);
		invite(gestor, cancelled, "PROFESSOR").expectStatus().isCreated();

		// Primero la da de baja un administrador y después, con su cuenta nueva, un gestor.
		deactivate(admin, escuela.user(Role.ADMIN).password(), docente.id(), docente.email());
		invite(admin, docente.email(), "PROFESSOR").expectStatus().isCreated();
		activate(docente.email());
		UUID again = liveId(escuela, docente.email());
		deactivate(gestor, escuela.user(Role.GESTOR).password(), again, docente.email());
		invite(gestor, docente.email(), "PROFESSOR").expectStatus().isCreated();
		// Anular la invitación nueva no borra ni agrega bajas.
		cancel(admin, escuela, docente.email());
		invite(gestor, docente.email(), "PROFESSOR").expectStatus().isCreated();
	}

	private static String secondEmail(TestOrganization organization) {
		return "segundo." + organization.slug() + "@example.com";
	}

	/** Otro gestor, activado y con su sesión. */
	private RestTestClient newGestor(TestOrganization organization) {
		String email = secondEmail(organization);
		invite(organization.as(Role.ADMIN), email, "GESTOR").expectStatus().isCreated();
		activate(email);
		TestSession session = TestOrganization.sessionIn(organization.login(email, PASSWORD)
				.expectStatus().isOk().returnResult());
		return http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();
	}

	private void activate(String email) {
		http.post().uri("/api/v1/auth/activation")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", mails.lastTokenTo(email), "password", PASSWORD))
				.exchange().expectStatus().isNoContent();
	}

	private static RestTestClient.ResponseSpec invite(RestTestClient as, String email, String role) {
		return as.post().uri("/api/v1/accounts/invitations")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", role))
				.exchange();
	}

	private static void deactivate(RestTestClient as, String password, UUID accountId, String email) {
		as.post().uri("/api/v1/accounts/{id}/deactivation", accountId)
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", password, "email", email))
				.exchange().expectStatus().isNoContent();
	}

	private void cancel(RestTestClient as, TestOrganization organization, String email) {
		as.delete().uri("/api/v1/accounts/{id}/invitation", liveId(organization, email))
				.exchange().expectStatus().isNoContent();
	}

	private static void expectRefused(RestTestClient.ResponseSpec response) {
		response.expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo("urn:aulaquest:problem:conflict");
	}

	private UUID liveId(TestOrganization organization, String email) {
		return jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ? "
				+ "and deactivated_at is null", UUID.class, organization.id(), email);
	}

	private void assertThatAccounts(TestOrganization organization, String email, int expected) {
		assertThat(jdbc.queryForObject("select count(*) from identity_account "
				+ "where organization_id = ? and email = ?", Integer.class, organization.id(), email))
				.isEqualTo(expected);
	}
}
