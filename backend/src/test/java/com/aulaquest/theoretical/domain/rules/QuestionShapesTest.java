package com.aulaquest.theoretical.domain.rules;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La lista de lo permitido de cada tipo, con cada límite en el borde (criterio 2 y 13). */
class QuestionShapesTest {

	private static final String TF_PAYLOAD = "{}";
	private static final String TF_KEY = "{\"value\": true}";

	@Test
	void el_enunciado_va_de_1_a_10000_caracteres_tambien_en_hangul() {
		assertThat(QuestionShapes.statement("  ¿Qué es?  ")).isEqualTo("¿Qué es?");
		assertThat(QuestionShapes.statement("a".repeat(10_000))).hasSize(10_000);
		assertThat(QuestionShapes.statement("한".repeat(10_000))).hasSize(10_000);
		rechaza(() -> QuestionShapes.statement("a".repeat(10_001)));
		rechaza(() -> QuestionShapes.statement("한".repeat(10_001)));
		rechaza(() -> QuestionShapes.statement("   "));
		rechaza(() -> QuestionShapes.statement(null));
	}

	@Test
	void opcion_multiple_de_2_a_20_opciones_con_texto_de_hasta_1000() {
		pasa(QuestionType.MULTIPLE_CHOICE, opciones(2, "x"), "{\"mode\":\"SINGLE\",\"correct\":\"o1\"}");
		pasa(QuestionType.MULTIPLE_CHOICE, opciones(20, "x"), "{\"mode\":\"SINGLE\",\"correct\":\"o20\"}");
		pasa(QuestionType.MULTIPLE_CHOICE, opciones(2, "한".repeat(1_000)), "{\"mode\":\"SINGLE\",\"correct\":\"o1\"}");
		falla(QuestionType.MULTIPLE_CHOICE, opciones(1, "x"), "{\"mode\":\"SINGLE\",\"correct\":\"o1\"}");
		falla(QuestionType.MULTIPLE_CHOICE, opciones(21, "x"), "{\"mode\":\"SINGLE\",\"correct\":\"o1\"}");
		falla(QuestionType.MULTIPLE_CHOICE, opciones(2, "x".repeat(1_001)), "{\"mode\":\"SINGLE\",\"correct\":\"o1\"}");
		falla(QuestionType.MULTIPLE_CHOICE, opciones(2, ""), "{\"mode\":\"SINGLE\",\"correct\":\"o1\"}");
		// La correcta tiene que ser una opción; SINGLE va con multiple false.
		falla(QuestionType.MULTIPLE_CHOICE, opciones(2, "x"), "{\"mode\":\"SINGLE\",\"correct\":\"o9\"}");
		falla(QuestionType.MULTIPLE_CHOICE, opciones(2, "x").replace("false", "true"),
				"{\"mode\":\"SINGLE\",\"correct\":\"o1\"}");
		falla(QuestionType.MULTIPLE_CHOICE, opciones(2, "x"), "{\"mode\":\"OTRO\",\"correct\":\"o1\"}");
	}

	@Test
	void los_identificadores_son_de_1_a_40_de_la_lista_y_no_se_repiten() {
		String cuarenta = "a".repeat(40);
		pasa(QuestionType.ORDERING, "{\"items\":[{\"id\":\"" + cuarenta + "\",\"text\":\"x\"},{\"id\":\"b_-9\",\"text\":\"y\"}]}",
				"{\"order\":[\"" + cuarenta + "\",\"b_-9\"]}");
		falla(QuestionType.ORDERING, "{\"items\":[{\"id\":\"" + cuarenta + "a\",\"text\":\"x\"},{\"id\":\"b\",\"text\":\"y\"}]}",
				"{\"order\":[\"" + cuarenta + "a\",\"b\"]}");
		falla(QuestionType.ORDERING, "{\"items\":[{\"id\":\"ñ\",\"text\":\"x\"},{\"id\":\"b\",\"text\":\"y\"}]}",
				"{\"order\":[\"ñ\",\"b\"]}");
		falla(QuestionType.ORDERING, "{\"items\":[{\"id\":\"A\",\"text\":\"x\"},{\"id\":\"b\",\"text\":\"y\"}]}",
				"{\"order\":[\"A\",\"b\"]}");
		falla(QuestionType.ORDERING, "{\"items\":[{\"id\":\"a\",\"text\":\"x\"},{\"id\":\"a\",\"text\":\"y\"}]}",
				"{\"order\":[\"a\",\"a\"]}");
		// El orden correcto nombra a todos, una vez cada uno.
		falla(QuestionType.ORDERING, "{\"items\":[{\"id\":\"a\",\"text\":\"x\"},{\"id\":\"b\",\"text\":\"y\"}]}",
				"{\"order\":[\"a\"]}");
	}

	@Test
	void los_pesos_positivos_suman_100_con_un_desvio_de_005() {
		String payload = opciones(3, "x").replace("false", "true");
		pasa(QuestionType.MULTIPLE_CHOICE, payload, "{\"mode\":\"WEIGHTED\",\"weights\":{\"o1\":50,\"o2\":49.95,\"o3\":-100}}");
		pasa(QuestionType.MULTIPLE_CHOICE, payload, "{\"mode\":\"WEIGHTED\",\"weights\":{\"o1\":33.33333,\"o2\":33.33333,\"o3\":33.33334}}");
		pasa(QuestionType.MULTIPLE_CHOICE, payload, "{\"mode\":\"WEIGHTED\",\"weights\":{\"o1\":50,\"o2\":50.05}}");
		falla(QuestionType.MULTIPLE_CHOICE, payload, "{\"mode\":\"WEIGHTED\",\"weights\":{\"o1\":50,\"o2\":49.9}}");
		falla(QuestionType.MULTIPLE_CHOICE, payload, "{\"mode\":\"WEIGHTED\",\"weights\":{\"o1\":100,\"o2\":-100.5}}");
		falla(QuestionType.MULTIPLE_CHOICE, payload, "{\"mode\":\"WEIGHTED\",\"weights\":{\"o1\":50,\"o2\":49.999999}}");
		falla(QuestionType.MULTIPLE_CHOICE, payload, "{\"mode\":\"WEIGHTED\",\"weights\":{\"o1\":50,\"o9\":50}}");
		falla(QuestionType.MULTIPLE_CHOICE, opciones(3, "x"), "{\"mode\":\"WEIGHTED\",\"weights\":{\"o1\":100}}");
	}

	@Test
	void la_penalidad_es_0_o_menos_100() {
		pasa(QuestionType.TRUE_FALSE, TF_PAYLOAD, "{\"value\": false, \"floor\": -100}");
		pasa(QuestionType.TRUE_FALSE, TF_PAYLOAD, "{\"value\": false, \"floor\": 0}");
		pasa(QuestionType.MULTIPLE_CHOICE, opciones(2, "x"), "{\"mode\":\"SINGLE\",\"correct\":\"o1\",\"floor\":-100}");
		falla(QuestionType.TRUE_FALSE, TF_PAYLOAD, "{\"value\": false, \"floor\": -50}");
		falla(QuestionType.TRUE_FALSE, TF_PAYLOAD, "{\"value\": false, \"floor\": \"-100\"}");
		falla(QuestionType.TRUE_FALSE, TF_PAYLOAD, "{\"value\": \"true\"}");
	}

	@Test
	void un_campo_fuera_de_la_lista_se_rechaza_tambien_la_clave_dentro_del_payload() {
		falla(QuestionType.MULTIPLE_CHOICE, "{\"options\":[{\"id\":\"a\",\"text\":\"x\"},{\"id\":\"b\",\"text\":\"y\"}],"
				+ "\"multiple\":false,\"correct\":\"a\"}", "{\"mode\":\"SINGLE\",\"correct\":\"a\"}");
		falla(QuestionType.MULTIPLE_CHOICE, "{\"options\":[{\"id\":\"a\",\"text\":\"x\",\"correct\":true},"
				+ "{\"id\":\"b\",\"text\":\"y\"}],\"multiple\":false}", "{\"mode\":\"SINGLE\",\"correct\":\"a\"}");
		falla(QuestionType.TRUE_FALSE, "{\"value\": true}", TF_KEY);
		falla(QuestionType.TRUE_FALSE, TF_PAYLOAD, "{\"value\": true, \"hint\": \"x\"}");
		falla(QuestionType.SHORT_ANSWER, "{\"accepted\":[\"x\"]}", "{\"accepted\":[\"x\"],\"typoTolerance\":false}");
		falla(QuestionType.NUMERIC, "{\"unit\":\"m\",\"value\":3}", "{\"value\":3,\"tolerance\":0}");
	}

	@Test
	void respuesta_corta_de_1_a_20_aceptadas_de_hasta_200() {
		String veinte = IntStream.rangeClosed(1, 20).mapToObj(i -> "\"r" + i + "\"").collect(Collectors.joining(","));
		pasa(QuestionType.SHORT_ANSWER, "{}", "{\"accepted\":[" + veinte + "],\"typoTolerance\":true}");
		pasa(QuestionType.SHORT_ANSWER, "{}", "{\"accepted\":[\"" + "한".repeat(200) + "\"],\"typoTolerance\":false}");
		falla(QuestionType.SHORT_ANSWER, "{}", "{\"accepted\":[" + veinte + ",\"r21\"],\"typoTolerance\":true}");
		falla(QuestionType.SHORT_ANSWER, "{}", "{\"accepted\":[],\"typoTolerance\":true}");
		falla(QuestionType.SHORT_ANSWER, "{}", "{\"accepted\":[\"" + "a".repeat(201) + "\"],\"typoTolerance\":false}");
		falla(QuestionType.SHORT_ANSWER, "{}", "{\"accepted\":[\"  \"],\"typoTolerance\":false}");
	}

	@Test
	void numerica_con_tolerancia_no_negativa_de_hasta_15_digitos_y_6_decimales() {
		pasa(QuestionType.NUMERIC, "{\"unit\":\"m/s\"}", "{\"value\":3.14,\"tolerance\":0.01}");
		pasa(QuestionType.NUMERIC, "{}", "{\"value\":123456789.123456,\"tolerance\":0}");
		falla(QuestionType.NUMERIC, "{}", "{\"value\":3.14,\"tolerance\":-0.01}");
		falla(QuestionType.NUMERIC, "{}", "{\"value\":3.1234567,\"tolerance\":0}");
		falla(QuestionType.NUMERIC, "{}", "{\"value\":1234567890.123456,\"tolerance\":0}");
		falla(QuestionType.NUMERIC, "{\"unit\":\"" + "m".repeat(21) + "\"}", "{\"value\":1,\"tolerance\":0}");
	}

	@Test
	void emparejar_un_par_por_cada_elemento_de_la_izquierda() {
		String payload = "{\"left\":[{\"id\":\"l1\",\"text\":\"a\"},{\"id\":\"l2\",\"text\":\"b\"}],"
				+ "\"right\":[{\"id\":\"r1\",\"text\":\"1\"},{\"id\":\"r2\",\"text\":\"2\"},{\"id\":\"r3\",\"text\":\"3\"}]}";
		pasa(QuestionType.MATCHING, payload, "{\"pairs\":{\"l1\":\"r2\",\"l2\":\"r1\"}}");
		falla(QuestionType.MATCHING, payload, "{\"pairs\":{\"l1\":\"r2\"}}");
		falla(QuestionType.MATCHING, payload, "{\"pairs\":{\"l1\":\"r2\",\"l2\":\"r9\"}}");
		falla(QuestionType.MATCHING, payload, "{\"pairs\":{\"l1\":\"r2\",\"l2\":\"r1\",\"l9\":\"r1\"}}");
	}

	@Test
	void payload_y_clave_juntos_hasta_262144_caracteres() {
		// 20 opciones de 1.000 caracteres de tres bytes pasan: se cuentan caracteres, no bytes.
		QuestionShapes.Shaped grande = QuestionShapes.question(QuestionType.MULTIPLE_CHOICE, "x",
				Json.parse(opciones(20, "한".repeat(1_000))), Json.parse("{\"mode\":\"SINGLE\",\"correct\":\"o1\"}"));
		assertThat(Json.length(grande.payload())).isGreaterThan(20_000);
		assertThat(QuestionShapes.MAX_QUESTION_JSON).isEqualTo(262_144);
	}

	@Test
	void la_respuesta_tiene_la_forma_de_su_tipo() {
		JsonNode tf = Json.parse(TF_PAYLOAD);
		assertThat(QuestionShapes.answer(QuestionType.TRUE_FALSE, tf, Json.parse("{\"value\":true}"))).isNotNull();
		rechaza(() -> QuestionShapes.answer(QuestionType.TRUE_FALSE, tf, Json.parse("{\"value\":\"true\"}")));
		rechaza(() -> QuestionShapes.answer(QuestionType.TRUE_FALSE, tf, Json.parse("{\"value\":true,\"x\":1}")));

		JsonNode mc = Json.parse(opciones(3, "x"));
		assertThat(QuestionShapes.answer(QuestionType.MULTIPLE_CHOICE, mc, Json.parse("{\"selected\":[\"o1\"]}"))).isNotNull();
		assertThat(QuestionShapes.answer(QuestionType.MULTIPLE_CHOICE, mc, Json.parse("{\"selected\":[]}"))).isNotNull();
		rechaza(() -> QuestionShapes.answer(QuestionType.MULTIPLE_CHOICE, mc, Json.parse("{\"selected\":[\"o9\"]}")));
		rechaza(() -> QuestionShapes.answer(QuestionType.MULTIPLE_CHOICE, mc, Json.parse("{\"selected\":[\"o1\",\"o1\"]}")));

		JsonNode corta = Json.parse("{}");
		assertThat(QuestionShapes.answer(QuestionType.SHORT_ANSWER, corta, Json.parse("{\"text\":\"" + "한".repeat(500) + "\"}")))
				.isNotNull();
		rechaza(() -> QuestionShapes.answer(QuestionType.SHORT_ANSWER, corta, Json.parse("{\"text\":\"" + "a".repeat(501) + "\"}")));
		rechaza(() -> QuestionShapes.answer(QuestionType.NUMERIC, Json.parse("{}"), Json.parse("{\"value\":\"3\"}")));

		JsonNode emparejar = Json.parse("{\"left\":[{\"id\":\"l1\",\"text\":\"a\"},{\"id\":\"l2\",\"text\":\"b\"}],"
				+ "\"right\":[{\"id\":\"r1\",\"text\":\"1\"},{\"id\":\"r2\",\"text\":\"2\"}]}");
		assertThat(QuestionShapes.answer(QuestionType.MATCHING, emparejar, Json.parse("{\"pairs\":{\"l1\":\"r1\"}}"))).isNotNull();
		rechaza(() -> QuestionShapes.answer(QuestionType.MATCHING, emparejar, Json.parse("{\"pairs\":{\"l3\":\"r1\"}}")));
	}

	/** El tope general va antes de la forma: 5.000 caracteres serializada pasa y 5.001 no. */
	@Test
	void una_respuesta_de_5000_caracteres_pasa_el_tope_y_una_de_5001_no() {
		JsonNode cincoMil = Json.parse("{\"text\":\"" + "한".repeat(4_989) + "\"}");
		JsonNode cincoMilUno = Json.parse("{\"text\":\"" + "한".repeat(4_990) + "\"}");
		assertThat(Json.length(cincoMil)).isEqualTo(5_000);
		QuestionShapes.requireAnswerSize(cincoMil);
		rechaza(() -> QuestionShapes.requireAnswerSize(cincoMilUno));
		rechaza(() -> QuestionShapes.answer(QuestionType.SHORT_ANSWER, Json.parse("{}"), cincoMilUno));
	}

	@Test
	void la_abierta_admite_solo_consigna_y_rubrica_de_hasta_5000_cada_una() {
		pasa(QuestionType.OPEN_ANSWER, "{}", "{}");
		pasa(QuestionType.OPEN_ANSWER, "{\"instructions\":\"" + "한".repeat(5_000) + "\"}",
				"{\"rubric\":\"" + "한".repeat(5_000) + "\"}");
		falla(QuestionType.OPEN_ANSWER, "{\"instructions\":\"" + "a".repeat(5_001) + "\"}", "{}");
		falla(QuestionType.OPEN_ANSWER, "{}", "{\"rubric\":\"" + "a".repeat(5_001) + "\"}");
		falla(QuestionType.OPEN_ANSWER, "{\"rubric\":\"x\"}", "{}");
		falla(QuestionType.OPEN_ANSWER, "{}", "{\"value\":true}");
		falla(QuestionType.OPEN_ANSWER, "{}", "{\"rubric\":1}");
	}

	/** El tope de la abierta se mide en el texto: con saltos de línea y comillas, el JSON pasa de 5.000. */
	@Test
	void la_respuesta_abierta_llega_a_5000_caracteres_de_texto_y_no_a_5001() {
		JsonNode payload = Json.parse("{}");
		JsonNode justa = Json.parse("{\"text\":\"" + "\\n\\\"".repeat(2_500) + "\"}");
		assertThat(justa.path("text").stringValue()).hasSize(5_000);
		assertThat(QuestionShapes.answer(QuestionType.OPEN_ANSWER, payload, justa)).isEqualTo(justa);
		assertThat(QuestionShapes.answer(QuestionType.OPEN_ANSWER, payload,
				Json.parse("{\"text\":\"" + "한".repeat(5_000) + "\"}"))).isNotNull();
		for (String mala : new String[] { "{\"text\":\"" + "a".repeat(5_001) + "\"}", "{}", "{\"text\":1}",
				"{\"text\":\"x\",\"points\":100}" }) {
			rechaza(() -> QuestionShapes.answer(QuestionType.OPEN_ANSWER, payload, Json.parse(mala)));
		}
	}

	private static String opciones(int cuantas, String texto) {
		return "{\"options\":[" + IntStream.rangeClosed(1, cuantas)
				.mapToObj(i -> "{\"id\":\"o" + i + "\",\"text\":\"" + texto + "\"}").collect(Collectors.joining(","))
				+ "],\"multiple\":false}";
	}

	private static void pasa(QuestionType type, String payload, String key) {
		assertThat(QuestionShapes.question(type, "Enunciado", Json.parse(payload), Json.parse(key))).isNotNull();
	}

	private static void falla(QuestionType type, String payload, String key) {
		rechaza(() -> QuestionShapes.question(type, "Enunciado", Json.parse(payload), Json.parse(key)));
	}

	private static void rechaza(Runnable action) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
