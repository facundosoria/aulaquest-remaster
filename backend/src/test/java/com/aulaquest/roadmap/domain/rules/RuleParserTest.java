package com.aulaquest.roadmap.domain.rules;

import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La lista de lo permitido de una regla (criterio 4, "un campo de más"): cada forma mal armada es 400. */
class RuleParserTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String A = "0b8f4a3e-5c1d-4e2f-9a7b-6c5d4e3f2a1b";
	private static final String B = "1c9e5b4f-6d2e-4f3a-8b8c-7d6e5f4a3b2c";

	@Test
	void lee_un_grupo_con_hojas_de_nodo_y_de_seccion_y_un_grupo_anidado() {
		Rule.Group rule = RuleParser.parse(json("""
				{"op": "AND", "minXp": 200, "operands": [
				  {"node": "%s"},
				  {"op": "OR", "operands": [{"section": "%s"}, {"node": "%s"}]}
				]}""".formatted(A, B, B)));

		assertThat(rule.op()).isEqualTo(Rule.Op.AND);
		assertThat(rule.minXp()).isEqualTo(200L);
		assertThat(rule.operands()).containsExactly(new Rule.NodeLeaf(UUID.fromString(A)),
				new Rule.Group(Rule.Op.OR, null, java.util.List.of(new Rule.SectionLeaf(UUID.fromString(B)),
						new Rule.NodeLeaf(UUID.fromString(B)))));
	}

	@Test
	void sin_regla_es_null() {
		assertThat(RuleParser.parse(null)).isNull();
		assertThat(RuleParser.parse(json("null"))).isNull();
	}

	@Test
	void lo_que_se_guarda_es_la_forma_normalizada_y_se_relee_igual() {
		Rule.Group rule = RuleParser.parse(json("""
				{"operands": [{"node": "%s"}], "minXp": null, "op": "OR"}""".formatted(A.toUpperCase())));

		String stored = RuleParser.write(rule);

		assertThat(stored).isEqualTo("{\"op\":\"OR\",\"operands\":[{\"node\":\"" + A + "\"}]}");
		assertThat(RuleParser.read(stored)).isEqualTo(rule);
	}

	@Test
	void un_campo_de_mas_en_un_grupo_o_en_una_hoja_es_400() {
		assertInvalid("{\"op\": \"AND\", \"operands\": [{\"node\": \"" + A + "\"}], \"mode\": \"x\"}");
		assertInvalid("{\"op\": \"AND\", \"operands\": [{\"node\": \"" + A + "\", \"weight\": 1}]}");
		assertInvalid("{\"op\": \"AND\", \"operands\": [{\"op\": \"OR\", \"operands\": [], \"minXp\": 1, \"node\": \""
				+ A + "\"}]}");
		assertInvalid("{\"op\": \"AND\", \"operands\": [{}]}");
	}

	@Test
	void node_y_section_juntos_es_400() {
		assertInvalid("{\"op\": \"AND\", \"operands\": [{\"node\": \"" + A + "\", \"section\": \"" + B + "\"}]}");
	}

	/**
	 * Una clave repetida es 400, en el grupo y en la hoja, venga del pedido o de la base (hallazgo 7 de la revisión,
	 * {@code regla-con-huecos}): un lector que se queda con la última haría que la lista de lo permitido no viera la
	 * primera.
	 */
	@Test
	void una_clave_repetida_es_400() {
		for (String repetida : java.util.List.of(
				"{\"op\": \"AND\", \"op\": \"OR\", \"operands\": [{\"node\": \"" + A + "\"}]}",
				"{\"op\": \"XOR\", \"op\": \"AND\", \"operands\": [{\"node\": \"" + A + "\"}]}",
				"{\"op\": \"AND\", \"minXp\": 1, \"minXp\": 2, \"operands\": [{\"node\": \"" + A + "\"}]}",
				"{\"op\": \"AND\", \"operands\": [], \"operands\": [{\"node\": \"" + A + "\"}]}",
				"{\"op\": \"AND\", \"operands\": [{\"node\": \"" + A + "\", \"node\": \"" + B + "\"}]}",
				"{\"op\": \"AND\", \"operands\": [{\"op\": \"OR\", \"op\": \"OR\", \"operands\": [{\"section\": \"" + B
						+ "\"}]}]}")) {
			assertThatThrownBy(() -> RuleParser.read(repetida)).as(repetida)
					.isInstanceOfSatisfying(ProblemException.class,
							problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
			assertThatThrownBy(() -> {
				try (JsonParser parser = JSON.createParser(repetida)) {
					RuleParser.readTree(parser);
				}
			}).as(repetida).isInstanceOfSatisfying(ProblemException.class,
					problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
		}
	}

	/** El lector estricto arma el mismo árbol que el de Jackson cuando no hay claves repetidas. */
	@Test
	void sin_claves_repetidas_el_lector_estricto_lee_lo_mismo() {
		String text = "{\"op\": \"AND\", \"minXp\": 200, \"operands\": [{\"node\": \"" + A
				+ "\"}, {\"op\": \"OR\", \"operands\": [{\"section\": \"" + B + "\"}]}], \"x\": [true, null, 1.5]}";
		try (JsonParser parser = JSON.createParser(text)) {
			assertThat(RuleParser.readTree(parser)).isEqualTo(json(text));
		}
	}

	/** Lo armado para colgar al lector estricto lo corta el tope de anidamiento del lector, sin agotar la pila. */
	@Test
	void el_lector_estricto_corta_lo_demasiado_hondo() {
		String hondo = "{\"op\": \"AND\", \"operands\": [".repeat(3_000) + "]}".repeat(3_000);
		assertThatThrownBy(() -> RuleParser.read(hondo)).isInstanceOf(tools.jackson.core.JacksonException.class);
	}

	@Test
	void un_op_desconocido_o_mal_escrito_es_400() {
		assertInvalid("{\"op\": \"XOR\", \"operands\": [{\"node\": \"" + A + "\"}]}");
		assertInvalid("{\"op\": \"and\", \"operands\": [{\"node\": \"" + A + "\"}]}");
		assertInvalid("{\"op\": 0, \"operands\": [{\"node\": \"" + A + "\"}]}");
		assertInvalid("{\"operands\": [{\"node\": \"" + A + "\"}]}");
	}

	@Test
	void un_tipo_equivocado_es_400() {
		assertInvalid("[]");
		assertInvalid("\"AND\"");
		assertInvalid("{\"node\": \"" + A + "\"}");
		assertInvalid("{\"op\": \"AND\", \"operands\": {\"node\": \"" + A + "\"}}");
		assertInvalid("{\"op\": \"AND\"}");
		assertInvalid("{\"op\": \"AND\", \"operands\": [\"" + A + "\"]}");
		assertInvalid("{\"op\": \"AND\", \"minXp\": \"200\", \"operands\": [{\"node\": \"" + A + "\"}]}");
		assertInvalid("{\"op\": \"AND\", \"minXp\": 200.5, \"operands\": [{\"node\": \"" + A + "\"}]}");
		assertInvalid("{\"op\": \"AND\", \"minXp\": 200.0, \"operands\": [{\"node\": \"" + A + "\"}]}");
		assertInvalid("{\"op\": \"AND\", \"minXp\": 99999999999999999999, \"operands\": [{\"node\": \"" + A + "\"}]}");
	}

	@Test
	void una_hoja_nombra_un_id_en_su_forma_canonica() {
		assertInvalid("{\"op\": \"AND\", \"operands\": [{\"node\": \"1-1-1-1-1\"}]}");
		assertInvalid("{\"op\": \"AND\", \"operands\": [{\"node\": 12}]}");
		assertInvalid("{\"op\": \"AND\", \"operands\": [{\"node\": null}]}");
		assertInvalid("{\"op\": \"AND\", \"operands\": [{\"section\": \"no-es-un-id-pero-tiene-36-caracteres\"}]}");
	}

	@Test
	void corta_antes_de_recorrer_algo_demasiado_hondo_o_ancho() {
		StringBuilder deep = new StringBuilder();
		for (int i = 0; i < 200; i++) {
			deep.append("{\"op\": \"AND\", \"operands\": [");
		}
		assertInvalid(deep + "]}".repeat(200));
		StringBuilder wide = new StringBuilder("{\"op\": \"OR\", \"operands\": [");
		for (int i = 0; i < 10_000; i++) {
			wide.append(i == 0 ? "" : ",").append("{\"node\": \"").append(UUID.randomUUID()).append("\"}");
		}
		assertInvalid(wide + "]}");
	}

	private static void assertInvalid(String text) {
		assertThatThrownBy(() -> RuleParser.parse(json(text)))
				.isInstanceOfSatisfying(ProblemException.class,
						problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}

	private static JsonNode json(String text) {
		return JSON.readTree(text);
	}
}
