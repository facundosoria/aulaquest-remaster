package com.aulaquest.identity;

import java.util.Map;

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

import static com.aulaquest.testsupport.TestSession.ACCESS_COOKIE;
import static com.aulaquest.testsupport.TestSession.REFRESH_COOKIE;
import static org.assertj.core.api.Assertions.assertThat;

/** Recuperar una clave olvidada con el enlace que llega por correo. */
@IntegrationTest
class RecuperarClaveIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String NEW_PASSWORD = "una clave nueva y larga";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;

	@Autowired
	RecuperarClaveIT(RestTestClient http, TestOrganizations organizations, SentMails mails, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.jdbc = jdbc;
	}

	@Test
	void con_el_enlace_del_correo_se_elige_una_clave_nueva_y_se_cierran_las_sesiones() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		TestSession abierta = escuela.signIn(Role.PROFESSOR);

		request(escuela.slug(), " " + docente.email().toUpperCase() + " ").expectStatus().isNoContent().expectBody().isEmpty();
		assertThat(mails.lastLinkTo(docente.email()))
				.startsWith("https://app.aulaquest.test/o/" + escuela.slug() + "/reset?token=");

		confirm(mails.lastTokenTo(docente.email()), NEW_PASSWORD).expectStatus().isNoContent();

		escuela.login(docente.email(), docente.password()).expectStatus().isUnauthorized();
		escuela.login(docente.email(), NEW_PASSWORD).expectStatus().isOk();
		http.get().uri("/api/v1/auth/me").cookie(ACCESS_COOKIE, abierta.accessToken())
				.exchange().expectStatus().isUnauthorized();
		http.post().uri("/api/v1/auth/refresh").cookie(REFRESH_COOKIE, abierta.refreshToken())
				.exchange().expectStatus().isUnauthorized();
		assertThat(mails.lastTo(docente.email()).subject()).isEqualTo("Cambió tu contraseña de AulaQuest");
	}

	@Test
	void pedirlo_para_un_email_sin_cuenta_responde_igual_y_no_manda_nada() {
		TestOrganization escuela = organizations.create();
		String nadie = "nadie-" + escuela.slug() + "@aulaquest.test";

		request(escuela.slug(), nadie).expectStatus().isNoContent().expectBody().isEmpty();

		assertThat(mails.countTo(nadie)).isZero();
	}

	@Test
	void un_enlace_inventado_anulado_por_otro_pedido_vencido_o_ya_usado_no_sirve() {
		TestOrganization escuela = organizations.create();
		TestUser alumno = escuela.user(Role.STUDENT);

		expectInvalidLink(confirm("un-token-inventado", NEW_PASSWORD));

		request(escuela.slug(), alumno.email()).expectStatus().isNoContent();
		String anulado = mails.lastTokenTo(alumno.email());
		request(escuela.slug(), alumno.email()).expectStatus().isNoContent();
		String vencido = mails.lastTokenTo(alumno.email());
		expectInvalidLink(confirm(anulado, NEW_PASSWORD));

		jdbc.update("update identity_one_time_token set expires_at = now() - interval '1 second' where account_id = ?",
				alumno.id());
		expectInvalidLink(confirm(vencido, NEW_PASSWORD));

		request(escuela.slug(), alumno.email()).expectStatus().isNoContent();
		String bueno = mails.lastTokenTo(alumno.email());
		confirm(bueno, NEW_PASSWORD).expectStatus().isNoContent();
		expectInvalidLink(confirm(bueno, "otra clave nueva y larga"));
		escuela.login(alumno.email(), NEW_PASSWORD).expectStatus().isOk();
	}

	@Test
	void una_clave_que_no_cumple_la_politica_no_gasta_el_enlace() {
		TestOrganization escuela = organizations.create();
		TestUser gestor = escuela.user(Role.GESTOR);
		request(escuela.slug(), gestor.email()).expectStatus().isNoContent();
		String token = mails.lastTokenTo(gestor.email());

		confirm(token, "once-letras")
				.expectStatus().isBadRequest()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
		escuela.login(gestor.email(), gestor.password()).expectStatus().isOk();

		confirm(token, NEW_PASSWORD).expectStatus().isNoContent();
	}

	@Test
	void el_cuarto_pedido_en_quince_minutos_se_frena_exista_o_no_el_email() {
		TestOrganization escuela = organizations.create();

		for (String email : new String[] {escuela.user(Role.ADMIN).email(), "nadie@aulaquest.test"}) {
			for (int i = 0; i < 3; i++) {
				request(escuela.slug(), email).expectStatus().isNoContent();
			}
			request(escuela.slug(), email)
					.expectStatus().isEqualTo(429)
					.expectHeader().exists("Retry-After")
					.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "too-many-attempts");
		}
	}

	@Test
	void una_cuenta_suspendida_cambia_la_clave_pero_sigue_sin_entrar() {
		TestOrganization escuela = organizations.create();
		TestUser alumno = escuela.user(Role.STUDENT);
		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", alumno.id());

		request(escuela.slug(), alumno.email()).expectStatus().isNoContent();
		confirm(mails.lastTokenTo(alumno.email()), NEW_PASSWORD).expectStatus().isNoContent();

		escuela.login(alumno.email(), NEW_PASSWORD)
				.expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "account-suspended");
	}

	@Test
	void elegir_la_clave_con_el_enlace_apaga_la_obligacion_de_cambiarla() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		jdbc.update("update identity_account set must_change_password = true where id = ?", docente.id());

		request(escuela.slug(), docente.email()).expectStatus().isNoContent();
		confirm(mails.lastTokenTo(docente.email()), NEW_PASSWORD).expectStatus().isNoContent();

		escuela.login(docente.email(), NEW_PASSWORD)
				.expectStatus().isOk()
				.expectBody().jsonPath("$.account.mustChangePassword").isEqualTo(false);
	}

	private RestTestClient.ResponseSpec request(String organization, String email) {
		return http.post().uri("/api/v1/auth/password/reset")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", organization, "email", email))
				.exchange();
	}

	private RestTestClient.ResponseSpec confirm(String token, String newPassword) {
		return http.post().uri("/api/v1/auth/password/reset/confirm")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", token, "newPassword", newPassword))
				.exchange();
	}

	private static void expectInvalidLink(RestTestClient.ResponseSpec response) {
		response.expectStatus().isBadRequest()
				.expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "invalid-link")
				.jsonPath("$.detail").isEqualTo("El enlace ya se usó o venció. Pedí uno nuevo.");
	}
}
