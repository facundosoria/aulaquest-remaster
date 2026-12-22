package com.aulaquest.platform.api.error;

import com.aulaquest.platform.PlatformTestBeans;
import com.aulaquest.testsupport.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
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

	/** Un 401 acá haría que el front dé la sesión por terminada y eche a la gente. */
	@Test
	void si_no_se_puede_comprobar_la_sesion_responde_503_sin_tocar_las_cookies() {
		http.get().uri("/api/v1/auth/me")
				.header(PlatformTestBeans.BASE_CAIDA, "si")
				.exchange()
				.expectStatus().isEqualTo(503)
				.expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.expectHeader().doesNotExist(HttpHeaders.SET_COOKIE)
				.expectBody()
				.jsonPath("$.type").isEqualTo("urn:aulaquest:problem:service-unavailable");
	}

	@Test
	void un_error_de_sql_al_comprobar_la_sesion_es_500_y_tampoco_401() {
		http.get().uri("/api/v1/auth/me")
				.header(PlatformTestBeans.BASE_CAIDA, "sql")
				.exchange()
				.expectStatus().isEqualTo(500)
				.expectBody().jsonPath("$.type").isEqualTo("urn:aulaquest:problem:internal-error");
	}
}
