package com.aulaquest.identity;

import java.time.Duration;
import java.util.Map;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.testsupport.TestSession.ACCESS_COOKIE;
import static com.aulaquest.testsupport.TestSession.REFRESH_COOKIE;
import static org.assertj.core.api.Assertions.assertThat;

/** Entrar, renovar y salir, por HTTP real y contra PostgreSQL. */
@IntegrationTest
class SesionIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	SesionIT(RestTestClient http, TestOrganizations organizations, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void entrar_devuelve_quien_es_y_deja_las_dos_cookies_protegidas() {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);

		TestSession session = TestOrganization.sessionIn(login(escuela.slug(), "  ADMIN@aulaquest.test ", admin.password())
				.expectStatus().isOk()
				.expectCookie().httpOnly(ACCESS_COOKIE, true).expectCookie().secure(ACCESS_COOKIE, true)
				.expectCookie().sameSite(ACCESS_COOKIE, "Strict").expectCookie().path(ACCESS_COOKIE, "/api")
				.expectCookie().maxAge(ACCESS_COOKIE, Duration.ofMinutes(10))
				.expectCookie().httpOnly(REFRESH_COOKIE, true).expectCookie().secure(REFRESH_COOKIE, true)
				.expectCookie().sameSite(REFRESH_COOKIE, "Strict").expectCookie().path(REFRESH_COOKIE, "/api/v1/auth")
				.expectCookie().maxAge(REFRESH_COOKIE, Duration.ofDays(7))
				.expectBody()
				.jsonPath("$.account.id").isEqualTo(admin.id().toString())
				.jsonPath("$.account.email").isEqualTo(admin.email())
				.jsonPath("$.account.role").isEqualTo("ADMIN")
				.jsonPath("$.account.passwordHash").doesNotExist()
				.jsonPath("$.organization.slug").isEqualTo(escuela.slug())
				// Los demás módulos también le dan permisos: acá se miran solo los de identity.
				.jsonPath("$.permissions[?(@ =~ /identity\\..*/)]")
				.isEqualTo(java.util.List.of("identity.accounts.create", "identity.accounts.invite", "identity.accounts.read"))
				.jsonPath("$.accessExpiresAt").isNotEmpty()
				.returnResult());

		http.get().uri("/api/v1/auth/me").cookie(ACCESS_COOKIE, session.accessToken())
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.account.id").isEqualTo(admin.id().toString())
				.jsonPath("$.organization.id").isEqualTo(escuela.id().toString())
				.jsonPath("$.permissions[?(@ =~ /identity\\..*/)]")
				.isEqualTo(java.util.List.of("identity.accounts.create", "identity.accounts.invite", "identity.accounts.read"));
	}

	@Test
	void un_email_que_no_existe_y_una_clave_equivocada_se_responden_igual_y_sin_cookies() {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);

		for (ResponseSpecOf attempt : new ResponseSpecOf[] {
				() -> login(escuela.slug(), "nadie@aulaquest.test", admin.password()),
				() -> login(escuela.slug(), admin.email(), "otra clave distinta")}) {
			attempt.exchange()
					.expectStatus().isUnauthorized()
					.expectCookie().doesNotExist(ACCESS_COOKIE)
					.expectCookie().doesNotExist(REFRESH_COOKIE)
					.expectBody()
					.jsonPath("$.type").isEqualTo(PROBLEM + "invalid-credentials")
					.jsonPath("$.detail").isEqualTo("El email o la contraseña no son correctos.");
		}
	}

	@Test
	void una_organizacion_que_no_existe_y_una_suspendida_se_responden_igual() {
		TestOrganization suspendida = organizations.create();
		TestUser admin = suspendida.user(Role.ADMIN);
		jdbc.update("update identity_organization set status = 'SUSPENDED' where id = ?", suspendida.id());

		// "demo" es la organización del perfil local: en cualquier otro perfil no tiene que existir.
		for (String slug : new String[] {"no-existe-" + suspendida.slug(), suspendida.slug(), "demo"}) {
			login(slug, admin.email(), admin.password())
					.expectStatus().isNotFound()
					.expectBody()
					.jsonPath("$.type").isEqualTo(PROBLEM + "not-found")
					.jsonPath("$.detail").isEqualTo("No existe esa organización.");
		}
	}

	@Test
	void el_estado_de_la_cuenta_se_dice_solo_a_quien_sabe_la_clave() {
		TestOrganization escuela = organizations.create();
		TestUser suspendida = escuela.user(Role.PROFESSOR);
		TestUser sinActivar = escuela.user(Role.STUDENT);
		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", suspendida.id());
		jdbc.update("update identity_account set status = 'PENDING_EMAIL' where id = ?", sinActivar.id());

		login(escuela.slug(), suspendida.email(), suspendida.password())
				.expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "account-suspended");
		login(escuela.slug(), sinActivar.email(), sinActivar.password())
				.expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "account-pending-activation");
		login(escuela.slug(), suspendida.email(), "otra clave distinta")
				.expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "invalid-credentials");
	}

	@Test
	void renovar_cambia_los_dos_tokens_y_el_anterior_sirve_solo_un_momento_mas() {
		TestOrganization escuela = organizations.create();
		TestSession first = escuela.signIn(Role.GESTOR);

		TestSession second = TestOrganization.sessionIn(refresh(first.refreshToken())
				.expectStatus().isOk()
				.expectBody().jsonPath("$.accessExpiresAt").isNotEmpty()
				.returnResult());

		assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
		me(second.accessToken()).expectStatus().isOk();
		// Dos pestañas renovando a la vez: la segunda llega con el token que la primera ya usó.
		refresh(first.refreshToken()).expectStatus().isOk();
	}

	@Test
	void presentar_un_token_de_renovacion_usado_hace_rato_cierra_la_sesion_para_todos() {
		TestOrganization escuela = organizations.create();
		TestSession stolen = escuela.signIn(Role.GESTOR);
		TestSession current = TestOrganization.sessionIn(refresh(stolen.refreshToken()).expectStatus().isOk().returnResult());
		jdbc.update("update identity_refresh_token set used_at = used_at - interval '31 seconds' where used_at is not null "
				+ "and session_id in (select id from identity_session where account_id = ?)", escuela.user(Role.GESTOR).id());

		refresh(stolen.refreshToken())
				.expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "session-closed");

		refresh(current.refreshToken())
				.expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "session-closed");
		me(current.accessToken()).expectStatus().isUnauthorized();
	}

	@Test
	void salir_borra_las_cookies_y_deja_sin_efecto_los_dos_tokens() {
		TestOrganization escuela = organizations.create();
		TestSession session = escuela.signIn(Role.STUDENT);

		http.post().uri("/api/v1/auth/logout").cookie(REFRESH_COOKIE, session.refreshToken())
				.exchange()
				.expectStatus().isNoContent()
				.expectCookie().maxAge(ACCESS_COOKIE, Duration.ZERO)
				.expectCookie().maxAge(REFRESH_COOKIE, Duration.ZERO);

		me(session.accessToken()).expectStatus().isUnauthorized();
		refresh(session.refreshToken())
				.expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "session-closed");
		// Salir de nuevo, ya sin sesión, no es un error.
		http.post().uri("/api/v1/auth/logout").exchange().expectStatus().isNoContent();
	}

	@Test
	void suspender_la_cuenta_o_la_organizacion_corta_las_sesiones_ya_abiertas() {
		TestOrganization escuela = organizations.create();
		TestSession deLaCuentaSuspendida = escuela.signIn(Role.PROFESSOR);
		TestSession deOtraCuenta = escuela.signIn(Role.ADMIN);

		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", escuela.user(Role.PROFESSOR).id());

		me(deLaCuentaSuspendida.accessToken()).expectStatus().isUnauthorized();
		refresh(deLaCuentaSuspendida.refreshToken()).expectStatus().isUnauthorized();
		me(deOtraCuenta.accessToken()).expectStatus().isOk();

		jdbc.update("update identity_organization set status = 'SUSPENDED' where id = ?", escuela.id());

		me(deOtraCuenta.accessToken()).expectStatus().isUnauthorized();
		refresh(deOtraCuenta.refreshToken()).expectStatus().isUnauthorized();
	}

	/** Las cookies viajan solas: lo que frena a otro sitio es de dónde dice venir el pedido. */
	@Test
	void un_pedido_que_modifica_desde_otro_sitio_se_rechaza_aunque_traiga_la_sesion() {
		TestOrganization escuela = organizations.create();
		TestSession session = escuela.signIn(Role.ADMIN);

		logoutFrom("https://sitio-ajeno.test", session)
				.expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
		me(session.accessToken()).expectStatus().isOk();

		logoutFrom("https://app.aulaquest.test", session).expectStatus().isNoContent();
		me(session.accessToken()).expectStatus().isUnauthorized();
	}

	private RestTestClient.ResponseSpec login(String organization, String email, String password) {
		return http.post().uri("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", organization, "email", email, "password", password))
				.exchange();
	}

	private RestTestClient.ResponseSpec refresh(String refreshToken) {
		return http.post().uri("/api/v1/auth/refresh").cookie(REFRESH_COOKIE, refreshToken).exchange();
	}

	private RestTestClient.ResponseSpec me(String accessToken) {
		return http.get().uri("/api/v1/auth/me").cookie(ACCESS_COOKIE, accessToken).exchange();
	}

	private RestTestClient.ResponseSpec logoutFrom(String origin, TestSession session) {
		return http.post().uri("/api/v1/auth/logout")
				.header(HttpHeaders.ORIGIN, origin)
				.cookie(ACCESS_COOKIE, session.accessToken())
				.cookie(REFRESH_COOKIE, session.refreshToken())
				.exchange();
	}

	@FunctionalInterface
	private interface ResponseSpecOf {
		RestTestClient.ResponseSpec exchange();
	}
}
