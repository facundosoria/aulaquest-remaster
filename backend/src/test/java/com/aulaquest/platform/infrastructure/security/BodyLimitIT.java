package com.aulaquest.platform.infrastructure.security;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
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
	void el_413_lleva_los_encabezados_de_seguridad() throws Exception {
		HttpResponse<String> response = send("POST", JSON, BodyPublishers.ofByteArray(login(LIMIT + 1)));

		assertThat(response.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
		assertThat(response.headers().firstValue("X-Frame-Options")).hasValue("DENY");
		assertThat(response.headers().firstValue("Cache-Control")).isPresent();
	}

	/**
	 * Tomcat descarta lo que no se leyó de un pedido rechazado. Si en vez de eso cortara la conexión, el cliente que
	 * todavía está mandando el cuerpo podría perder el 413 ({@code server.tomcat.max-swallow-size}).
	 */
	@Test
	void un_rechazo_sin_leer_el_cuerpo_le_llega_a_quien_todavia_lo_manda() throws Exception {
		int size = 5 * 1024 * 1024 + 1;
		String headers = "POST /api/v1/auth/login HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/json\r\n"
				+ "Content-Length: " + size + "\r\n\r\n";
		try (Socket socket = new Socket("localhost", port)) {
			socket.setSoTimeout(20_000);
			OutputStream out = socket.getOutputStream();
			BufferedReader in = new BufferedReader(
					new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

			out.write(headers.getBytes(StandardCharsets.UTF_8));
			out.write(login(size));
			out.flush();

			assertThat(in.lines()).first().asString().startsWith("HTTP/1.1 413");
		}
	}

	/** El {@code %zz} no se puede decodificar: si alguien leyera el formulario antes del rechazo, no sería 415. */
	@Test
	void un_formulario_es_415_sin_leerlo_venga_por_donde_venga() throws Exception {
		byte[] form = ("a=%zz&b=" + "b".repeat(LIMIT)).getBytes(StandardCharsets.UTF_8);

		for (String method : new String[] {"POST", "PUT", "PATCH", "DELETE"}) {
			HttpResponse<String> response =
					send(method, "Application/X-WWW-Form-Urlencoded; charset=UTF-8", chunked(form));

			assertThat(response.statusCode()).as(method).isEqualTo(415);
			assertThat(response.body()).contains("urn:aulaquest:problem:unsupported-media-type");
		}
	}

	/** Este lo lee Tomcat al pedirle un parámetro, pasa de su propio tope y salía como 500. */
	@Test
	void un_formulario_por_post_bien_escrito_y_grande_no_es_500() throws Exception {
		byte[] form = ("a=1&b=" + "b".repeat(LIMIT)).getBytes(StandardCharsets.UTF_8);

		assertThat(send("POST", "application/x-www-form-urlencoded", chunked(form)).statusCode()).isEqualTo(415);
	}

	/** Tomcat leería las partes por fuera de la cuenta: con multipart apagado nadie las lee. */
	@Test
	void un_multipart_no_se_lee() throws Exception {
		byte[] broken = "--x\r\nsin terminar".getBytes(StandardCharsets.UTF_8);

		assertThat(send("POST", "multipart/form-data; boundary=x", chunked(broken)).statusCode()).isEqualTo(415);
	}
}
