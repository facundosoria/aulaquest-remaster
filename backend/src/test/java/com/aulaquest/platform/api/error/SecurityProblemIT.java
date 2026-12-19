package com.aulaquest.platform.api.error;

import com.aulaquest.testsupport.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/** Un rechazo de la cadena de seguridad sale con el mismo formato que cualquier otro error. */
@IntegrationTest
class SecurityProblemIT {

	private final RestTestClient http;

	@Autowired
	SecurityProblemIT(RestTestClient http) {
		this.http = http;
	}

	@Test
	void una_ruta_que_no_es_publica_responde_401_como_problem() {
		http.get().uri("/api/v1/cualquier-cosa")
				.exchange()
				.expectStatus().isUnauthorized()
				.expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.expectBody()
				.jsonPath("$.type").isEqualTo("urn:aulaquest:problem:unauthenticated")
				.jsonPath("$.title").isEqualTo("Sin sesión válida");
	}
}
