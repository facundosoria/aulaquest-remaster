package com.aulaquest.identity;

import java.util.Map;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/** Quién puede ver y crear cuentas, y qué cuentas se pueden crear. */
@IntegrationTest
class CuentasIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String INITIAL_PASSWORD = "clave inicial de la cuenta";

	private final RestTestClient http;
	private final TestOrganizations organizations;

	@Autowired
	CuentasIT(RestTestClient http, TestOrganizations organizations) {
		this.http = http;
		this.organizations = organizations;
	}

	@Test
	void un_alumno_no_ve_las_cuentas() {
		TestOrganization escuela = organizations.create();

		escuela.as(Role.STUDENT).get().uri("/api/v1/accounts")
				.exchange()
				.expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
	}

	@Test
	void un_gestor_ve_las_cuentas_pero_no_las_crea() {
		TestOrganization escuela = organizations.create();

		escuela.as(Role.GESTOR).get().uri("/api/v1/accounts")
				.exchange()
				.expectStatus().isOk()
				.expectBody().jsonPath("$.totalItems").isEqualTo(4);
		escuela.as(Role.GESTOR).get().uri("/api/v1/accounts/{id}", escuela.user(Role.STUDENT).id())
				.exchange()
				.expectStatus().isOk()
				.expectBody().jsonPath("$.role").isEqualTo("STUDENT");
		create(escuela.as(Role.GESTOR), "nueva@aulaquest.test", INITIAL_PASSWORD)
				.expectStatus().isForbidden();
	}

	@Test
	void el_listado_viene_paginado_y_ordenado_por_apellido() {
		TestOrganization escuela = organizations.create();

		escuela.as(Role.ADMIN).get().uri("/api/v1/accounts?page=1&size=3")
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.page").isEqualTo(1)
				.jsonPath("$.size").isEqualTo(3)
				.jsonPath("$.totalItems").isEqualTo(4)
				.jsonPath("$.items.length()").isEqualTo(1)
				// Los apellidos de prueba son el nombre del rol: ADMIN, GESTOR, PROFESSOR y, último, STUDENT.
				.jsonPath("$.items[0].id").isEqualTo(escuela.user(Role.STUDENT).id().toString());
		escuela.as(Role.ADMIN).get().uri("/api/v1/accounts?size=101")
				.exchange()
				.expectStatus().isBadRequest();
	}

	@Test
	void un_administrador_crea_otro_que_puede_entrar_y_tiene_que_cambiar_la_clave() {
		TestOrganization escuela = organizations.create();

		create(escuela.as(Role.ADMIN), " Segunda.Admin@aulaquest.test", INITIAL_PASSWORD)
				.expectStatus().isCreated()
				.expectHeader().exists("Location")
				.expectBody()
				.jsonPath("$.email").isEqualTo("segunda.admin@aulaquest.test")
				.jsonPath("$.role").isEqualTo("ADMIN")
				.jsonPath("$.status").isEqualTo("ACTIVE")
				.jsonPath("$.mustChangePassword").isEqualTo(true);

		http.post().uri("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", "segunda.admin@aulaquest.test",
						"password", INITIAL_PASSWORD))
				.exchange()
				.expectStatus().isOk()
				.expectBody().jsonPath("$.account.mustChangePassword").isEqualTo(true);
	}

	@Test
	void no_se_crea_con_un_email_que_ya_esta_ni_con_una_clave_debil() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);

		create(admin, escuela.user(Role.STUDENT).email(), INITIAL_PASSWORD)
				.expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "conflict");
		create(admin, "corta@aulaquest.test", "once-letras")
				.expectStatus().isBadRequest()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
		create(admin, "comun@aulaquest.test", "password1234")
				.expectStatus().isBadRequest();
		create(admin, "", INITIAL_PASSWORD)
				.expectStatus().isBadRequest()
				.expectBody().jsonPath("$.errors.email").exists();
	}

	private static RestTestClient.ResponseSpec create(RestTestClient as, String email, String password) {
		return as.post().uri("/api/v1/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Nueva", "lastNames", "Cuenta", "password", password))
				.exchange();
	}
}
