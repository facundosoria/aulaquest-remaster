package com.aulaquest.platform.infrastructure.security;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;

import static org.assertj.core.api.Assertions.assertThat;

/** El tope en el servidor de verdad: quién lee el cuerpo y con qué forma sale el 413. */
@IntegrationTest
class BodyLimitIT {

	private static final int LIMIT = 2 * 1024 * 1024;
	private static final String JSON = "application/json";

	@LocalServerPort
	private int port;

	@Autowired
	private TestOrganizations organizations;

	private final HttpClient http = HttpClient.newHttpClient();

	/** Un login de {@code size} bytes, con el relleno adentro del objeto para que haya que leerlo todo. */
	private static byte[] login(int size) {
		String start = "{\"organization\":\"no-existe\",\"email\":\"a@b.test\",\"password\":\"x\"";
		return (start + " ".repeat(size - start.length() - 1) + "}").getBytes(StandardCharsets.UTF_8);
	}

	/** Sin {@code Content-Length}: viaja por partes. */
	private static BodyPublisher chunked(byte[] body) {
		return BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body));
	}

	private HttpResponse<String> send(String method, String contentType, BodyPublisher body)
			throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/login"))
				.header("Content-Type", contentType)
				.method(method, body)
				.build();
		return http.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private static void assertTooLarge(HttpResponse<String> response) {
		assertThat(response.statusCode()).isEqualTo(413);
		assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
		assertThat(response.body()).contains("urn:aulaquest:problem:payload-too-large");
	}

	@Test
	void justo_en_el_tope_llega_al_endpoint_y_con_un_byte_mas_es_413() throws Exception {
		assertThat(send("POST", JSON, BodyPublishers.ofByteArray(login(LIMIT))).statusCode()).isEqualTo(404);
		assertTooLarge(send("POST", JSON, BodyPublishers.ofByteArray(login(LIMIT + 1))));
	}

	@Test
	void por_partes_se_corta_al_leer_y_sale_como_413_y_no_como_cuerpo_ilegible() throws Exception {
		assertThat(send("POST", JSON, chunked(login(LIMIT))).statusCode()).isEqualTo(404);
		assertTooLarge(send("POST", JSON, chunked(login(LIMIT + 1))));
	}

	/** Cortado dentro de una lista, el lector de JSON envuelve el error: igual tiene que ser 413. */
	@Test
	void cortado_a_mitad_de_una_lista_tambien_es_413() throws Exception {
		String cookies = String.join("; ", organizations.create().as(Role.ADMIN).get().uri("/api/v1/auth/me")
				.exchange().returnResult().getRequestHeaders().getValuesAsList(HttpHeaders.COOKIE));
		String id = "\"" + UUID.randomUUID() + "\",";
		byte[] body = ("{\"forumIds\":[" + id.repeat(LIMIT / id.length() + 1) + "]}").getBytes(StandardCharsets.UTF_8);
		HttpRequest request = HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/api/v1/community/cohorts/" + UUID.randomUUID()
						+ "/forums/order"))
				.header("Content-Type", JSON)
				.header("Cookie", cookies)
				.PUT(chunked(body))
				.build();

		assertTooLarge(http.send(request, HttpResponse.BodyHandlers.ofString()));
	}

	@Test
	void el_formulario_que_spring_lee_antes_de_la_seguridad_tambien_tiene_tope() throws Exception {
		byte[] form = ("a=" + "b".repeat(LIMIT)).getBytes(StandardCharsets.UTF_8);

		assertTooLarge(send("PUT", "application/x-www-form-urlencoded", chunked(form)));
	}
}
