package com.aulaquest.platform.api;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Medio emoji (un surrogate suelto) es 400 antes de llegar a la base, que lo guardaba como "?" (n.º 670). */
@IntegrationTest
class MedioEmojiIT {

	private static final String URL = "/api/v1/courses/course-bases";

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	MedioEmojiIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void medio_emoji_es_400_dice_el_campo_y_no_devuelve_el_texto() {
		RestTestClient docente = organizations.create().as(Role.PROFESSOR);
		String nombre = "Materia " + UUID.randomUUID();

		for (String mitad : List.of("\\ud83d", "\\udc00", "\\udc00\\ud83d")) {
			Map<String, Object> problema = rechazado(docente, "{\"name\":\"" + nombre + mitad + "\"}");
			assertThat(problema).containsEntry("errors", Map.of("name",
					"Tiene medio carácter (un surrogate suelto), que no se puede guardar."));
			assertThat(problema.toString()).doesNotContain(nombre);
		}
		assertThat(rechazado(docente, "{\"name\":\"x\",\"otra\":{\"lista\":[\"a\",\"\\ud83d\"]}}").get("errors"))
				.asString().startsWith("{otra.lista[1]=");
		// En un nombre de campo también es 400, y el nombre no se repite.
		assertThat(rechazado(docente, "{\"name\":\"x\",\"otra\":{\"secreto\\udc00\":1}}")).asString()
				.doesNotContain("secreto");
		assertThat(rechazado(docente, "{\"secreto\\udc00\":1}")).asString()
				.doesNotContain("secreto");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM courses_course_base WHERE name LIKE ?", Integer.class,
				nombre + "%")).isZero();
	}

	@Test
	void un_cuerpo_muy_anidado_no_agranda_la_respuesta() {
		String cuerpo = ("{\"" + "n".repeat(40) + "\":").repeat(499) + "\"\\ud83d\"" + "}".repeat(499);

		assertThat(rechazado(organizations.create().as(Role.PROFESSOR), cuerpo).toString()).hasSizeLessThan(600);
	}

	@Test
	void un_emoji_entero_uno_compuesto_y_otros_alfabetos_entran_igual() {
		RestTestClient docente = organizations.create().as(Role.PROFESSOR);

		for (String texto : List.of("😀", "👨‍👩‍👧 👍🏽 🇦🇷", "Ñandú 漢字 ไทย العربية 𝐀")) {
			String nombre = texto + " " + UUID.randomUUID();
			assertThat(body(post(docente, "{\"name\":\"" + nombre + "\"}").expectStatus().isCreated()))
					.containsEntry("name", nombre);
		}
		// El par escrito con escapes es el mismo emoji.
		String sufijo = " " + UUID.randomUUID();
		assertThat(body(post(docente, "{\"name\":\"\\ud83d\\ude00" + sufijo + "\"}").expectStatus().isCreated()))
				.containsEntry("name", "😀" + sufijo);
	}

	private static RestTestClient.ResponseSpec post(RestTestClient client, String json) {
		return client.post().uri(URL).contentType(MediaType.APPLICATION_JSON).body(json).exchange();
	}

	private static Map<String, Object> rechazado(RestTestClient client, String json) {
		Map<String, Object> problem = body(post(client, json).expectStatus().isBadRequest());
		assertThat(problem).containsEntry("type", "urn:aulaquest:problem:validation-error");
		return problem;
	}

	private static Map<String, Object> body(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult()
				.getResponseBody();
	}
}
