package com.aulaquest.platform.api;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lo que PostgreSQL no puede guardar (un U+0000 o una fecha absurda) se rechaza con 400 antes de llegar a la base
 * ({@code PLAN.md} §11 n.º 221 y 222).
 */
@IntegrationTest
class EntradasQueNoSeGuardanIT {

	private static final String NUL = "a\u0000b";

	private final TestOrganizations organizations;
	private final int port;

	@Autowired
	EntradasQueNoSeGuardanIT(TestOrganizations organizations, Environment environment) {
		this.organizations = organizations;
		this.port = environment.getRequiredProperty("local.server.port", Integer.class);
	}

	@Test
	void entrar_con_nul_es_400_exista_o_no_la_cuenta() {
		TestOrganization escuela = organizations.create();
		TestUser real = escuela.user(Role.STUDENT);

		rechazado(escuela.login(real.email(), NUL));
		rechazado(escuela.login("nadie@aulaquest.test", NUL));
		rechazado(escuela.login(real.email() + NUL, real.password()));
	}

	@Test
	void un_nul_en_un_valor_en_un_nombre_de_campo_o_anidado_es_400() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);

		rechazado(post(docente, "/api/v1/courses/course-bases", Map.of("name", NUL)));
		rechazado(post(docente, "/api/v1/courses/course-bases", Map.of("name", "Materia", NUL, "x")));
		rechazado(post(docente, "/api/v1/courses/course-bases",
				Map.of("name", "Materia", "otra", Map.of("lista", List.of(NUL)))));
		rechazado(escuela.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/{key}", "PAR-12")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("value", Map.of("initial_lives", 1, "max_lives", 3), "reason", NUL)).exchange());
	}

	@Test
	void un_nul_en_un_parametro_de_consulta_es_400_y_sin_sesion_sigue_siendo_401() {
		TestOrganization escuela = organizations.create();

		rechazado(escuela.as(Role.ADMIN).get().uri("/api/v1/accounts?page=0&x={x}", NUL).exchange());
		escuela.login("nadie@aulaquest.test", "x").expectStatus().isUnauthorized();
		organizations.create().as(Role.STUDENT).get().uri("/api/v1/accounts").exchange().expectStatus().isForbidden();
	}

	@Test
	void una_fecha_fuera_de_rango_es_400_y_los_bordes_se_leen() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		String materia = (String) body(post(docente, "/api/v1/courses/course-bases",
				Map.of("name", "Materia " + UUID.randomUUID())).expectStatus().isCreated()).get("id");
		LocalDate inicio = LocalDate.now(ZoneOffset.UTC).plusDays(2);

		for (String fin : List.of("+999999999-12-31", "+10000-01-01", "1899-12-31", "-4800-01-01")) {
			rechazado(post(docente, "/api/v1/courses/cohorts",
					Map.of("courseBaseId", materia, "startDate", inicio.toString(), "endDate", fin)));
		}
		post(docente, "/api/v1/courses/cohorts",
				Map.of("courseBaseId", materia, "startDate", inicio.toString(), "endDate", "9999-12-31"))
				.expectStatus().isCreated();
	}

	@Test
	void una_codificacion_invalida_o_mil_parametros_no_rompen_a_quien_no_los_lee() {
		TestOrganization escuela = organizations.create();
		String muchos = IntStream.range(0, 1100).mapToObj(i -> "a" + i + "=1").collect(Collectors.joining("&"));

		for (String consulta : List.of("x=%zz", "x=%ff", muchos)) {
			assertThat(login(escuela, consulta)).as(consulta.substring(0, Math.min(20, consulta.length())))
					.startsWith("HTTP/1.1 200");
		}
	}

	@Test
	void un_nul_en_el_nombre_o_en_el_valor_de_un_parametro_es_400() {
		TestOrganization escuela = organizations.create();

		for (String consulta : List.of("a%00=1", "x=a%00b", "x=%zz&a%00b")) {
			assertThat(login(escuela, consulta)).as(consulta).startsWith("HTTP/1.1 400")
					.contains("urn:aulaquest:problem:validation-error");
		}
		// "%2500" es el texto "%00", no el carácter.
		assertThat(login(escuela, "x=%2500")).startsWith("HTTP/1.1 200");
	}

	@Test
	void el_nul_se_ve_sea_cual_sea_el_juego_de_caracteres() {
		RestTestClient docente = organizations.create().as(Role.PROFESSOR);
		// La é en Latin-1 no es UTF-8 válido: quien lea los bytes como UTF-8 no llega a ver el NUL de después.
		String cuerpo = "{\"x\":\"é\",\"name\":\"a\\u0000b\"}";

		for (Charset juego : List.of(StandardCharsets.ISO_8859_1, StandardCharsets.UTF_16, StandardCharsets.UTF_8)) {
			rechazado(docente.post().uri("/api/v1/courses/course-bases")
					.header(HttpHeaders.CONTENT_TYPE, "application/json;charset=" + juego.name())
					.body(cuerpo.getBytes(juego)).exchange());
		}
	}

	/** Entra con la consulta tal cual, sin que ningún cliente la recodifique. Devuelve la respuesta entera. */
	private String login(TestOrganization escuela, String consulta) {
		TestUser user = escuela.user(Role.STUDENT);
		byte[] cuerpo = ("{\"organization\":\"" + escuela.slug() + "\",\"email\":\"" + user.email()
				+ "\",\"password\":\"" + user.password() + "\"}").getBytes(StandardCharsets.UTF_8);
		try (Socket socket = new Socket("localhost", port)) {
			socket.setSoTimeout(30_000);
			OutputStream out = socket.getOutputStream();
			out.write(("POST /api/v1/auth/login?" + consulta + " HTTP/1.1\r\nHost: localhost:" + port
					+ "\r\nContent-Type: application/json\r\nContent-Length: " + cuerpo.length
					+ "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
			out.write(cuerpo);
			out.flush();
			return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static RestTestClient.ResponseSpec post(RestTestClient client, String path, Object body) {
		return client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	private static void rechazado(RestTestClient.ResponseSpec response) {
		Map<String, Object> problem = body(response.expectStatus().isBadRequest());
		assertThat(problem).containsEntry("type", "urn:aulaquest:problem:validation-error");
	}

	private static Map<String, Object> body(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult()
				.getResponseBody();
	}
}
