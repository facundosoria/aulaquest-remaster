package com.aulaquest;

import com.aulaquest.testsupport.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que ningún unitario ve: la aplicación completa arranca contra un PostgreSQL vacío. */
@IntegrationTest
class AulaQuestApplicationIT {

	private final RestTestClient http;
	private final JdbcTemplate jdbc;

	@Autowired
	AulaQuestApplicationIT(RestTestClient http, JdbcTemplate jdbc) {
		this.http = http;
		this.jdbc = jdbc;
	}

	@Test
	void flyway_aplica_las_migraciones_sobre_una_base_vacia() {
		Integer aplicadas = jdbc.queryForObject(
				"SELECT COUNT(*) FROM flyway_schema_history WHERE success", Integer.class);

		assertThat(aplicadas).isPositive();
	}

	@Test
	void el_health_responde_up_sin_sesion() {
		http.get().uri("/actuator/health")
				.exchange()
				.expectStatus().isOk()
				.expectBody().jsonPath("$.status").isEqualTo("UP");
	}

	@Test
	void la_version_es_publica() {
		http.get().uri("/api/v1/version")
				.exchange()
				.expectStatus().isOk()
				.expectBody().jsonPath("$.application").isEqualTo("aulaquest");
	}
}
