package com.aulaquest.platform.infrastructure.security;

import java.net.URI;

import com.aulaquest.platform.PlatformTestBeans;
import com.aulaquest.testsupport.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** El tope puesto en la cadena de verdad: qué rutas alcanza y que corre antes que todo lo demás. */
@IntegrationTest
class RateLimitIT {

	private static final String FORWARDED = "X-Forwarded-For";
	private static final String AGOTADA = "198.51.100.200";

	private final RestTestClient http;

	@Autowired
	RateLimitIT(RestTestClient http, RateLimiter limiter) {
		this.http = http;
		while (limiter.acquire(AGOTADA).isEmpty()) {
			// Se vacía el balde de una IP que solo usa este test.
		}
	}

	@Test
	void pasado_el_tope_responde_429_antes_de_mirar_el_cuerpo() {
		http.post().uri("/api/v1/auth/login")
				.header(FORWARDED, AGOTADA)
				.contentType(MediaType.APPLICATION_JSON)
				.body("esto no es JSON")
				.exchange()
				.expectStatus().isEqualTo(429)
				.expectHeader().exists(HttpHeaders.RETRY_AFTER)
				.expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.expectBody()
				.jsonPath("$.type").isEqualTo("urn:aulaquest:problem:too-many-attempts");
	}

	@Test
	void corre_antes_de_buscar_la_sesion() {
		http.get().uri("/api/v1/auth/me")
				.header(FORWARDED, AGOTADA)
				.header(PlatformTestBeans.BASE_CAIDA, "si")
				.exchange()
				.expectStatus().isEqualTo(429);
	}

	@Test
	void una_ruta_escrita_de_otra_forma_tambien_cuenta() {
		http.get().uri(uri -> URI.create(uri.build() + "/api/v1/%61uth/me"))
				.header(FORWARDED, AGOTADA)
				.exchange()
				.expectStatus().isEqualTo(429);
	}

	/**
	 * Con {@code native} o {@code framework}, el contenedor reemplazaría la dirección de la conexión por la
	 * reenviada creyendo a todo rango privado, y Spring Boot lo prende solo en una nube si no se dice nada.
	 */
	@Test
	void el_contenedor_no_reescribe_la_direccion_de_la_conexion(@Autowired Environment environment) {
		assertThat(environment.getProperty("server.forward-headers-strategy")).isEqualTo("none");
	}

	@Test
	void otra_ip_y_las_rutas_que_no_son_de_sesion_siguen_pasando() {
		http.get().uri("/api/v1/auth/me").header(FORWARDED, "198.51.100.201")
				.exchange().expectStatus().isUnauthorized();
		http.get().uri("/api/v1/version").header(FORWARDED, AGOTADA)
				.exchange().expectStatus().isOk();
	}
}
