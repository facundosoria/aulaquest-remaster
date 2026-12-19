package com.aulaquest.identity;

import java.time.Duration;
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
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.testsupport.TestSession.ACCESS_COOKIE;
import static com.aulaquest.testsupport.TestSession.REFRESH_COOKIE;
import static org.assertj.core.api.Assertions.assertThat;

/** Cambiar la clave propia, y la clave inicial que hay que cambiar antes de hacer otra cosa. */
@IntegrationTest
class CambiarClaveIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String NEW_PASSWORD = "una clave nueva y larga";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;

	@Autowired
	CambiarClaveIT(RestTestClient http, TestOrganizations organizations, SentMails mails) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
	}

	@Test
	void cambiar_la_clave_cierra_todas_las_sesiones_y_se_entra_con_la_nueva() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		TestSession enElCelular = escuela.signIn(Role.PROFESSOR);
		TestSession enLaCompu = escuela.signIn(Role.PROFESSOR);

		change(enLaCompu, docente.password(), NEW_PASSWORD)
				.expectStatus().isNoContent()
				.expectCookie().maxAge(ACCESS_COOKIE, Duration.ZERO)
				.expectCookie().maxAge(REFRESH_COOKIE, Duration.ZERO);

		me(enLaCompu).expectStatus().isUnauthorized();
		me(enElCelular).expectStatus().isUnauthorized();
		escuela.login(docente.email(), docente.password()).expectStatus().isUnauthorized();
		escuela.login(docente.email(), NEW_PASSWORD).expectStatus().isOk();
		assertThat(mails.lastTo(docente.email()).subject()).isEqualTo("Cambió tu contraseña de AulaQuest");
	}

	@Test
	void con_la_clave_actual_equivocada_o_una_nueva_que_no_sirve_no_cambia_nada() {
		TestOrganization escuela = organizations.create();
		TestUser alumno = escuela.user(Role.STUDENT);
		TestSession session = escuela.signIn(Role.STUDENT);
		int mailsBefore = mails.countTo(alumno.email());

		change(session, "otra clave distinta", NEW_PASSWORD)
				.expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "invalid-credentials");
		change(session, alumno.password(), alumno.password())
				.expectStatus().isBadRequest()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
		change(session, alumno.password(), "once-letras")
				.expectStatus().isBadRequest()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");

		me(session).expectStatus().isOk();
		escuela.login(alumno.email(), alumno.password()).expectStatus().isOk();
		assertThat(mails.countTo(alumno.email())).isEqualTo(mailsBefore);
	}

	@Test
	void sin_sesion_no_se_cambia_ninguna_clave() {
		http.post().uri("/api/v1/auth/password/change")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", "clave de prueba", "newPassword", NEW_PASSWORD))
				.exchange()
				.expectStatus().isUnauthorized();
	}

	@Test
	void quien_recibio_una_clave_inicial_no_puede_hacer_otra_cosa_hasta_cambiarla() {
		TestOrganization escuela = organizations.create();
		String email = "nueva.admin@aulaquest.test";
		String initial = "clave inicial de la cuenta";
		escuela.as(Role.ADMIN).post().uri("/api/v1/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Nueva", "lastNames", "Admin", "password", initial))
				.exchange()
				.expectStatus().isCreated();
		TestSession conClaveInicial = TestOrganization.sessionIn(
				escuela.login(email, initial).expectStatus().isOk().returnResult());

		accounts(conClaveInicial)
				.expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "password-change-required");
		me(conClaveInicial).expectStatus().isOk()
				.expectBody().jsonPath("$.account.mustChangePassword").isEqualTo(true);

		change(conClaveInicial, initial, NEW_PASSWORD).expectStatus().isNoContent();

		TestSession conClavePropia = TestOrganization.sessionIn(
				escuela.login(email, NEW_PASSWORD).expectStatus().isOk().returnResult());
		accounts(conClavePropia).expectStatus().isOk();
	}

	private RestTestClient.ResponseSpec change(TestSession session, String currentPassword, String newPassword) {
		return http.post().uri("/api/v1/auth/password/change")
				.cookie(ACCESS_COOKIE, session.accessToken())
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", currentPassword, "newPassword", newPassword))
				.exchange();
	}

	private RestTestClient.ResponseSpec me(TestSession session) {
		return http.get().uri("/api/v1/auth/me").cookie(ACCESS_COOKIE, session.accessToken()).exchange();
	}

	private RestTestClient.ResponseSpec accounts(TestSession session) {
		return http.get().uri("/api/v1/accounts").cookie(ACCESS_COOKIE, session.accessToken()).exchange();
	}
}
