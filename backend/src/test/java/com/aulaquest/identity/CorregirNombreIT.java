package com.aulaquest.identity;

import java.text.Normalizer;
import java.util.Map;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Cada persona corrige su nombre. */
@IntegrationTest
class CorregirNombreIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	CorregirNombreIT(RestTestClient http, TestOrganizations organizations, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void cambia_solo_el_nombre_propio_y_lo_guarda_normalizado() {
		TestOrganization escuela = organizations.create();
		TestUser alumno = escuela.user(Role.STUDENT);

		rename(escuela.as(Role.STUDENT), Map.of("firstNames", "  Jose\u0301    Mari\u0301a  ", "lastNames", "de  la O",
				"role", "ADMIN", "email", "otro@aulaquest.test", "status", "SUSPENDED"));

		assertThat(row(alumno)).containsEntry("first_names", "Jos\u00e9 Mar\u00eda").containsEntry("last_names", "de la O")
				.containsEntry("role", "STUDENT").containsEntry("status", "ACTIVE").containsEntry("email", alumno.email());
		assertThat(jdbc.queryForObject("select count(*) from identity_account where organization_id = ? "
				+ "and first_names = 'Usuario'", Integer.class, escuela.id())).isEqualTo(3);
	}

	@Test
	void el_tope_se_mide_normalizado_y_lo_que_no_es_un_nombre_no_entra() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		// Cien sílabas de hangul descompuestas son trescientos caracteres al llegar y cien guardados.
		String longest = "\uD55C".repeat(100);
		String decomposed = Normalizer.normalize(longest, Normalizer.Form.NFD);
		assertThat(decomposed).hasSize(300);

		rename(docente, Map.of("firstNames", decomposed, "lastNames", "a".repeat(100))).expectStatus().isOk()
				.expectBody().jsonPath("$.firstNames").isEqualTo(longest);

		for (Map<String, String> invalid : java.util.List.of(Map.of("firstNames", "a".repeat(101), "lastNames", "B"),
				Map.of("firstNames", "A", "lastNames", "b".repeat(101)),
				Map.of("firstNames", "A" + " ".repeat(1000), "lastNames", "B"),
				Map.of("firstNames", "http://x.test", "lastNames", "B"),
				Map.of("firstNames", "A", "lastNames", "   "), Map.of("firstNames", "Solo"))) {
			rename(docente, invalid).expectStatus().isBadRequest().expectBody().jsonPath("$.type")
					.isEqualTo("urn:aulaquest:problem:validation-error");
		}
		assertThat(row(escuela.user(Role.PROFESSOR))).containsEntry("first_names", longest)
				.containsEntry("last_names", "a".repeat(100));
	}

	@Test
	void cada_cambio_de_nombre_deja_constancia_y_repetirlo_no() {
		TestOrganization escuela = organizations.create();
		TestUser alumno = escuela.user(Role.STUDENT);
		RestTestClient signedIn = escuela.as(Role.STUDENT);
		// El nombre de otra persona se puede poner: queda anotado quién lo hizo y qué decía antes.
		Map<String, String> other = Map.of("firstNames", "a".repeat(100), "lastNames", "b".repeat(100));

		rename(signedIn, other).expectStatus().isOk();
		rename(signedIn, other).expectStatus().isOk();

		assertThat(jdbc.queryForList("select actor_id, action, previous_value, new_value from identity_account_change "
				+ "where account_id = ?", alumno.id())).containsExactly(Map.of("actor_id", alumno.id(), "action",
						"NAME_CHANGED", "previous_value", "Usuario STUDENT", "new_value",
						"a".repeat(100) + " " + "b".repeat(100)));
	}

	@Test
	void sin_sesion_no_se_cambia_nada() {
		rename(http, Map.of("firstNames", "A", "lastNames", "B")).expectStatus().isUnauthorized();
	}

	private Map<String, Object> row(TestUser user) {
		return jdbc.queryForMap("select first_names, last_names, role, status, email from identity_account where id = ?",
				user.id());
	}

	private static RestTestClient.ResponseSpec rename(RestTestClient client, Map<String, String> body) {
		return client.patch().uri("/api/v1/auth/me").contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}
}
