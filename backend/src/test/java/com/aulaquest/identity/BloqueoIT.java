package com.aulaquest.identity;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.testsupport.TestSession.ACCESS_COOKIE;

/** El freno a quien prueba claves. Cuánto dura cada bloqueo lo prueba {@code AttemptCounterTest}. */
@IntegrationTest
class BloqueoIT {

	private static final String WRONG = "otra clave distinta";

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	BloqueoIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void el_sexto_intento_se_frena_aunque_traiga_la_clave_correcta() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);

		failFiveTimes(escuela, admin.email());

		expectLocked(escuela.login(admin.email(), admin.password()), 30)
				.expectCookie().doesNotExist(ACCESS_COOKIE);
		// El freno es de esa organización: el mismo email entra a la otra.
		otra.login(admin.email(), admin.password()).expectStatus().isOk();
	}

	@Test
	void pasado_el_bloqueo_entra_y_el_contador_vuelve_a_cero() {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		failFiveTimes(escuela, admin.email());
		expectLocked(escuela.login(admin.email(), WRONG), 30);

		letTheLockPass(escuela);
		escuela.login(admin.email(), admin.password()).expectStatus().isOk();

		// Si entrar bien no borrara los bloqueos, este sería el segundo y duraría 60 segundos.
		failFiveTimes(escuela, admin.email());
		expectLocked(escuela.login(admin.email(), WRONG), 30);
	}

	@Test
	void el_segundo_bloqueo_seguido_dura_el_doble() {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		failFiveTimes(escuela, admin.email());
		expectLocked(escuela.login(admin.email(), WRONG), 30);
		letTheLockPass(escuela);

		failFiveTimes(escuela, admin.email());

		expectLocked(escuela.login(admin.email(), WRONG), 60);
	}

	/** Si solo se contara para las cuentas que existen, el bloqueo diría cuáles son. */
	@Test
	void un_email_que_no_existe_se_frena_igual() {
		TestOrganization escuela = organizations.create();

		failFiveTimes(escuela, "nadie@aulaquest.test");

		expectLocked(escuela.login(" Nadie@aulaquest.test", WRONG), 30);
	}

	private static void failFiveTimes(TestOrganization organization, String email) {
		for (int i = 0; i < 5; i++) {
			organization.login(email, WRONG)
					.expectStatus().isUnauthorized()
					.expectBody().jsonPath("$.type").isEqualTo("urn:aulaquest:problem:invalid-credentials");
		}
	}

	private static RestTestClient.ResponseSpec expectLocked(RestTestClient.ResponseSpec response, int seconds) {
		response.expectStatus().isEqualTo(429)
				.expectHeader().valueEquals("Retry-After", String.valueOf(seconds))
				.expectBody()
				.jsonPath("$.type").isEqualTo("urn:aulaquest:problem:too-many-attempts")
				.jsonPath("$.retryAfterSeconds").isEqualTo(seconds);
		return response;
	}

	private void letTheLockPass(TestOrganization organization) {
		jdbc.update("update identity_attempt_counter set locked_until = now() - interval '1 second' "
				+ "where organization_id = ?", organization.id());
	}
}
