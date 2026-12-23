package com.aulaquest.theoretical.domain.rules;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que ve el alumno: solo los campos públicos de cada tipo, en el orden del intento. */
class PublicViewTest {

	@Test
	void copia_solo_los_campos_publicos_aunque_el_guardado_traiga_otros() {
		// Un payload guardado con un campo de más (no debería pasar QuestionShapes, pero si pasara, no sale).
		JsonNode guardado = Json.parse("{\"options\":[{\"id\":\"a\",\"text\":\"x\",\"correct\":true},{\"id\":\"b\",\"text\":\"y\"}],"
				+ "\"multiple\":false,\"answers\":[\"secreto\"]}");

		JsonNode vista = PublicView.of(QuestionType.MULTIPLE_CHOICE, guardado, null);

		assertThat(Json.write(vista)).isEqualTo("{\"options\":[{\"id\":\"a\",\"text\":\"x\"},{\"id\":\"b\",\"text\":\"y\"}],"
				+ "\"multiple\":false}");
	}

	@Test
	void cada_tipo_tiene_exactamente_sus_campos_publicos() {
		assertThat(Json.write(PublicView.of(QuestionType.TRUE_FALSE, Json.parse("{\"value\":true}"), null))).isEqualTo("{}");
		assertThat(Json.write(PublicView.of(QuestionType.SHORT_ANSWER, Json.parse("{\"accepted\":[\"x\"]}"), null)))
				.isEqualTo("{}");
		assertThat(Json.write(PublicView.of(QuestionType.NUMERIC, Json.parse("{\"unit\":\"m\",\"value\":3}"), null)))
				.isEqualTo("{\"unit\":\"m\"}");
		assertThat(Json.write(PublicView.of(QuestionType.NUMERIC, Json.parse("{}"), null))).isEqualTo("{}");
	}

	@Test
	void emparejar_y_ordenar_salen_en_el_orden_del_intento() {
		JsonNode emparejar = Json.parse("{\"left\":[{\"id\":\"l1\",\"text\":\"a\"},{\"id\":\"l2\",\"text\":\"b\"}],"
				+ "\"right\":[{\"id\":\"r1\",\"text\":\"1\"},{\"id\":\"r2\",\"text\":\"2\"}],\"pairs\":{\"l1\":\"r1\"}}");
		assertThat(Json.write(PublicView.of(QuestionType.MATCHING, emparejar, List.of("r2", "r1"))))
				.isEqualTo("{\"left\":[{\"id\":\"l1\",\"text\":\"a\"},{\"id\":\"l2\",\"text\":\"b\"}],"
						+ "\"right\":[{\"id\":\"r2\",\"text\":\"2\"},{\"id\":\"r1\",\"text\":\"1\"}]}");

		JsonNode ordenar = Json.parse("{\"items\":[{\"id\":\"a\",\"text\":\"A\"},{\"id\":\"b\",\"text\":\"B\"},"
				+ "{\"id\":\"c\",\"text\":\"C\"}],\"order\":[\"a\",\"b\",\"c\"]}");
		assertThat(Json.write(PublicView.of(QuestionType.ORDERING, ordenar, List.of("c", "a", "b"))))
				.isEqualTo("{\"items\":[{\"id\":\"c\",\"text\":\"C\"},{\"id\":\"a\",\"text\":\"A\"},{\"id\":\"b\",\"text\":\"B\"}]}");
	}

	@Test
	void de_la_abierta_sale_solo_la_consigna() {
		JsonNode guardado = Json.parse("{\"instructions\":\"Explicá\",\"rubric\":\"secreto\"}");
		assertThat(Json.write(PublicView.of(QuestionType.OPEN_ANSWER, guardado, null)))
				.isEqualTo("{\"instructions\":\"Explicá\"}");
		assertThat(Json.write(PublicView.of(QuestionType.OPEN_ANSWER, Json.parse("{}"), null))).isEqualTo("{}");
	}
}
