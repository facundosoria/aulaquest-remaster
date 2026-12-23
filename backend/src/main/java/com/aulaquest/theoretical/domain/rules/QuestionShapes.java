package com.aulaquest.theoretical.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import tools.jackson.databind.JsonNode;

/**
 * La forma de cada tipo de pregunta: por tipo, la <b>lista de lo permitido</b> del {@code payload} (lo que
 * ve el alumno), de la clave y de la respuesta, con sus límites. Todo lo que entra pasa por acá
 * (preguntas nuevas, ediciones y respuestas): un campo que no está en la lista es 400, aunque se llame
 * como uno de otro lugar ({@code correct} dentro del {@code payload}) ({@code PLAN.md} §11 n.º 153).
 *
 * <p>Límites del viejo: enunciado de hasta 10.000 caracteres ({@code th-props:502}); {@code payload} y
 * clave juntos hasta 262.144 ({@code :503}); respuesta hasta 5.000 ({@code :205}); identificadores de 1 a
 * 40 ({@code th/validation/impl/OptionIdsValidator.java:27}); pesos de -100 a 100 con cinco decimales y
 * positivos que suman 100 con un desvío de 0,05 ({@code MultipleChoicePayloadValidator.java:37-49}); piso
 * 0 o -100 ({@code th/grading/ScoringRule.java:22-25}); en emparejar, cada elemento de la izquierda con un
 * solo par y a uno de la derecha que existe ({@code MatchingPayloadValidator.java:79-86}). Nuevos: de 2 a 20
 * opciones, elementos y pares de 1 a 1.000 caracteres; de 1 a 20 respuestas aceptadas de hasta 200
 * ({@code PLAN.md} §11 n.º 154).
 *
 * <p>La abierta tiene sus topes: consigna, rúbrica y respuesta de hasta 5.000 caracteres cada una, contados en el
 * texto; el tope de la respuesta serializada no le corre, porque saltos de línea y comillas lo pasarían
 * ({@code PLAN.md} §11 n.º 410).
 *
 * <p>Los textos se cuentan en caracteres (puntos de código) y los JSON, serializados.
 */
public final class QuestionShapes {

	public static final int MAX_STATEMENT = 10_000;
	public static final int MAX_QUESTION_JSON = 262_144;
	public static final int MAX_ANSWER_JSON = 5_000;
	public static final int MIN_ITEMS = 2;
	public static final int MAX_ITEMS = 20;
	public static final int MAX_ITEM_TEXT = 1_000;
	public static final int MAX_ACCEPTED = 20;
	public static final int MAX_ACCEPTED_TEXT = 200;
	public static final int MAX_SHORT_ANSWER = 500;
	public static final int MAX_UNIT = 20;
	public static final int MAX_OPEN_TEXT = 5_000;
	public static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,40}");

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final BigDecimal WEIGHT_DEVIATION = new BigDecimal("0.05");
	private static final int WEIGHT_SCALE = 5;
	private static final int NUMBER_SCALE = 6;
	private static final int NUMBER_PRECISION = 15;

	private QuestionShapes() {
	}

	/** Una pregunta revisada: el enunciado recortado y los dos JSON con decimales exactos. */
	public record Shaped(String statement, JsonNode payload, JsonNode answerKey) {
	}

	/** Revisa una pregunta entera; lanza {@code VALIDATION_ERROR} con lo primero que no cumple. */
	public static Shaped question(QuestionType type, String statement, JsonNode payload, JsonNode answerKey) {
		if (type == null) {
			throw invalid("Falta el tipo de la pregunta.");
		}
		String text = statement(statement);
		JsonNode exactPayload = Json.exact(present(payload, "payload"));
		JsonNode exactKey = Json.exact(present(answerKey, "answerKey"));
		switch (type) {
			case MULTIPLE_CHOICE -> multipleChoice(exactPayload, exactKey);
			case TRUE_FALSE -> trueFalse(exactPayload, exactKey);
			case SHORT_ANSWER -> shortAnswer(exactPayload, exactKey);
			case NUMERIC -> numeric(exactPayload, exactKey);
			case MATCHING -> matching(exactPayload, exactKey);
			case ORDERING -> ordering(exactPayload, exactKey);
			case OPEN_ANSWER -> openAnswer(exactPayload, exactKey);
		}
		if ((long) Json.length(exactPayload) + Json.length(exactKey) > MAX_QUESTION_JSON) {
			throw invalid("El payload y la clave juntos tienen como mucho " + MAX_QUESTION_JSON + " caracteres.");
		}
		return new Shaped(text, exactPayload, exactKey);
	}

	/** El enunciado: obligatorio, recortado, de 1 a 10.000 caracteres. Texto plano. */
	public static String statement(String raw) {
		String text = raw == null ? "" : raw.strip();
		if (text.isEmpty()) {
			throw invalid("Falta el enunciado.");
		}
		if (length(text) > MAX_STATEMENT) {
			throw invalid("El enunciado tiene como mucho " + MAX_STATEMENT + " caracteres.");
		}
		return text;
	}

	/**
	 * Revisa una respuesta contra la forma del tipo y lo que hay en el {@code payload} (no se marca una
	 * opción que no existe). La clave no hace falta para esto.
	 */
	public static JsonNode answer(QuestionType type, JsonNode payload, JsonNode answer) {
		JsonNode exact = Json.exact(present(answer, "answer"));
		if (type != QuestionType.OPEN_ANSWER) {
			requireAnswerSize(exact);
		}
		switch (type) {
			case MULTIPLE_CHOICE -> {
				fields(exact, "answer", Set.of("selected"), Set.of());
				distinctIdsWithin(exact.path("selected"), "answer.selected", ids(payload.path("options")), false);
			}
			case TRUE_FALSE -> {
				fields(exact, "answer", Set.of("value"), Set.of());
				bool(exact.path("value"), "answer.value");
			}
			case SHORT_ANSWER -> {
				fields(exact, "answer", Set.of("text"), Set.of());
				text(exact.path("text"), "answer.text", 0, MAX_SHORT_ANSWER);
			}
			case NUMERIC -> {
				fields(exact, "answer", Set.of("value"), Set.of());
				number(exact.path("value"), "answer.value");
			}
			case MATCHING -> {
				fields(exact, "answer", Set.of("pairs"), Set.of());
				pairs(exact.path("pairs"), "answer.pairs", ids(payload.path("left")), ids(payload.path("right")), false);
			}
			case ORDERING -> {
				fields(exact, "answer", Set.of("order"), Set.of());
				distinctIdsWithin(exact.path("order"), "answer.order", ids(payload.path("items")), false);
			}
			case OPEN_ANSWER -> {
				fields(exact, "answer", Set.of("text"), Set.of());
				openText(exact.path("text"), "answer.text", "La respuesta");
			}
		}
		return exact;
	}

	/** El tope general de una respuesta (todos los tipos menos la abierta), antes de mirar su forma: 5.000 caracteres serializada. */
	static void requireAnswerSize(JsonNode answer) {
		if (Json.length(answer) > MAX_ANSWER_JSON) {
			throw invalid("La respuesta tiene como mucho " + MAX_ANSWER_JSON + " caracteres.");
		}
	}

	private static void multipleChoice(JsonNode payload, JsonNode key) {
		fields(payload, "payload", Set.of("options", "multiple"), Set.of());
		Set<String> options = items(payload.path("options"), "payload.options");
		boolean multiple = bool(payload.path("multiple"), "payload.multiple");
		String mode = key.path("mode").isString() ? key.path("mode").stringValue() : "";
		switch (mode) {
			case "SINGLE" -> {
				fields(key, "answerKey", Set.of("mode", "correct"), Set.of("floor"));
				String correct = id(key.path("correct"), "answerKey.correct");
				if (!options.contains(correct)) {
					throw invalid("answerKey.correct no es una de las opciones.");
				}
				if (multiple) {
					throw invalid("Con el modo SINGLE, payload.multiple es false.");
				}
			}
			case "WEIGHTED" -> {
				fields(key, "answerKey", Set.of("mode", "weights"), Set.of("floor"));
				weights(key.path("weights"), options);
				if (!multiple) {
					throw invalid("Con el modo WEIGHTED, payload.multiple es true.");
				}
			}
			default -> throw invalid("answerKey.mode es SINGLE o WEIGHTED.");
		}
		floor(key.path("floor"));
	}

	private static void trueFalse(JsonNode payload, JsonNode key) {
		fields(payload, "payload", Set.of(), Set.of());
		fields(key, "answerKey", Set.of("value"), Set.of("floor"));
		bool(key.path("value"), "answerKey.value");
		floor(key.path("floor"));
	}

	private static void shortAnswer(JsonNode payload, JsonNode key) {
		fields(payload, "payload", Set.of(), Set.of());
		fields(key, "answerKey", Set.of("accepted", "typoTolerance"), Set.of());
		JsonNode accepted = key.path("accepted");
		if (!accepted.isArray() || accepted.isEmpty() || accepted.size() > MAX_ACCEPTED) {
			throw invalid("answerKey.accepted trae de 1 a " + MAX_ACCEPTED + " respuestas.");
		}
		for (JsonNode one : accepted) {
			if (text(one, "answerKey.accepted", 1, MAX_ACCEPTED_TEXT).isBlank()) {
				throw invalid("Una respuesta aceptada no puede estar en blanco.");
			}
		}
		bool(key.path("typoTolerance"), "answerKey.typoTolerance");
	}

	private static void numeric(JsonNode payload, JsonNode key) {
		fields(payload, "payload", Set.of(), Set.of("unit"));
		if (payload.has("unit")) {
			text(payload.path("unit"), "payload.unit", 1, MAX_UNIT);
		}
		fields(key, "answerKey", Set.of("value", "tolerance"), Set.of());
		limited(key.path("value"), "answerKey.value");
		if (limited(key.path("tolerance"), "answerKey.tolerance").signum() < 0) {
			throw invalid("answerKey.tolerance es 0 o más.");
		}
	}

	private static void matching(JsonNode payload, JsonNode key) {
		fields(payload, "payload", Set.of("left", "right"), Set.of());
		Set<String> left = items(payload.path("left"), "payload.left");
		Set<String> right = items(payload.path("right"), "payload.right");
		fields(key, "answerKey", Set.of("pairs"), Set.of());
		pairs(key.path("pairs"), "answerKey.pairs", left, right, true);
	}

	private static void ordering(JsonNode payload, JsonNode key) {
		fields(payload, "payload", Set.of("items"), Set.of());
		Set<String> items = items(payload.path("items"), "payload.items");
		fields(key, "answerKey", Set.of("order"), Set.of());
		distinctIdsWithin(key.path("order"), "answerKey.order", items, true);
	}

	/** La consigna (la ve el alumno) y la rúbrica (nunca) son texto plano y optativos. */
	private static void openAnswer(JsonNode payload, JsonNode key) {
		fields(payload, "payload", Set.of(), Set.of("instructions"));
		if (payload.has("instructions")) {
			openText(payload.path("instructions"), "payload.instructions", "La consigna");
		}
		fields(key, "answerKey", Set.of(), Set.of("rubric"));
		if (key.has("rubric")) {
			openText(key.path("rubric"), "answerKey.rubric", "La rúbrica");
		}
	}

	/** @param shown cómo se le nombra a quien escribió */
	private static void openText(JsonNode node, String name, String shown) {
		requireWellFormed(text(node, name, 0, MAX_OPEN_TEXT), shown);
	}

	/**
	 * Sin medio par sustituto suelto (medio emoji): al pasar a UTF-8 se guardaría {@code ?}, o sea otra cosa que la
	 * que llegó.
	 */
	static void requireWellFormed(String text, String name) {
		if (text.codePoints().anyMatch(c -> c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE)) {
			throw invalid(name + " tiene un carácter cortado (por ejemplo, medio emoji). Borralo o escribilo de nuevo y "
					+ "guardá otra vez.");
		}
	}

	/** Exactamente esos campos: los obligatorios están y no hay ninguno fuera de la lista. */
	private static void fields(JsonNode node, String name, Set<String> required, Set<String> optional) {
		if (node == null || !node.isObject()) {
			throw invalid(name + " es un objeto.");
		}
		for (String field : node.propertyNames()) {
			if (!required.contains(field) && !optional.contains(field)) {
				throw invalid(name + " no admite el campo '" + field + "'.");
			}
		}
		for (String field : required) {
			if (!node.has(field) || node.get(field).isNull()) {
				throw invalid("Falta " + name + "." + field + ".");
			}
		}
	}

	/** Opciones o elementos: de 2 a 20 objetos {@code {id, text}}, sin repetir el id. Devuelve los ids. */
	private static Set<String> items(JsonNode array, String name) {
		if (!array.isArray() || array.size() < MIN_ITEMS || array.size() > MAX_ITEMS) {
			throw invalid(name + " trae de " + MIN_ITEMS + " a " + MAX_ITEMS + " elementos.");
		}
		Set<String> ids = new HashSet<>();
		for (JsonNode item : array) {
			fields(item, name + "[]", Set.of("id", "text"), Set.of());
			if (!ids.add(id(item.path("id"), name + "[].id"))) {
				throw invalid(name + " repite un id.");
			}
			if (text(item.path("text"), name + "[].text", 1, MAX_ITEM_TEXT).isBlank()) {
				throw invalid(name + "[].text no puede estar en blanco.");
			}
		}
		return ids;
	}

	/** Los ids de opciones o elementos de un {@code payload} ya revisado. */
	private static Set<String> ids(JsonNode array) {
		Set<String> ids = new HashSet<>();
		for (JsonNode item : array) {
			ids.add(item.path("id").stringValue(""));
		}
		return ids;
	}

	/** Una lista de ids sin repetir, todos de {@code allowed}; con {@code all}, tiene que traerlos todos. */
	private static void distinctIdsWithin(JsonNode array, String name, Set<String> allowed, boolean all) {
		if (!array.isArray()) {
			throw invalid(name + " es una lista.");
		}
		Set<String> seen = new HashSet<>();
		for (JsonNode element : array) {
			String id = id(element, name + "[]");
			if (!allowed.contains(id)) {
				throw invalid(name + " nombra un id que no existe: " + id + ".");
			}
			if (!seen.add(id)) {
				throw invalid(name + " repite " + id + ".");
			}
		}
		if (all && !seen.equals(allowed)) {
			throw invalid(name + " tiene que nombrar a todos los elementos.");
		}
	}

	/** Pares izquierda → derecha; con {@code all}, uno por cada elemento de la izquierda. */
	private static void pairs(JsonNode node, String name, Set<String> left, Set<String> right, boolean all) {
		if (!node.isObject()) {
			throw invalid(name + " es un objeto.");
		}
		for (Map.Entry<String, JsonNode> pair : node.properties()) {
			if (!left.contains(pair.getKey())) {
				throw invalid(name + " nombra un elemento de la izquierda que no existe: " + pair.getKey() + ".");
			}
			if (!right.contains(id(pair.getValue(), name + "." + pair.getKey()))) {
				throw invalid(name + " nombra un elemento de la derecha que no existe.");
			}
		}
		if (all && !node.propertyNames().containsAll(left)) {
			throw invalid(name + " trae un par por cada elemento de la izquierda.");
		}
	}

	/** Pesos por opción, de -100 a 100 con hasta 5 decimales; los positivos suman 100 ± 0,05. */
	private static void weights(JsonNode weights, Set<String> options) {
		if (!weights.isObject() || weights.isEmpty()) {
			throw invalid("answerKey.weights trae un peso por opción.");
		}
		Map<String, BigDecimal> values = new LinkedHashMap<>();
		for (Map.Entry<String, JsonNode> weight : weights.properties()) {
			if (!options.contains(weight.getKey())) {
				throw invalid("answerKey.weights nombra una opción que no existe: " + weight.getKey() + ".");
			}
			if (!weight.getValue().isNumber()) {
				throw invalid("Cada peso es un número.");
			}
			BigDecimal value = weight.getValue().decimalValue();
			if (value.abs().compareTo(HUNDRED) > 0 || value.stripTrailingZeros().scale() > WEIGHT_SCALE) {
				throw invalid("Cada peso va de -100 a 100 con hasta " + WEIGHT_SCALE + " decimales.");
			}
			values.put(weight.getKey(), value);
		}
		BigDecimal positive = values.values().stream().filter(v -> v.signum() > 0)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		if (positive.subtract(HUNDRED).abs().compareTo(WEIGHT_DEVIATION) > 0) {
			throw invalid("Los pesos positivos suman 100 (con un desvío de 0,05); suman " + positive.toPlainString() + ".");
		}
	}

	/** El piso: sin él, 0; si viene, 0 o -100 ({@code th/grading/ScoringRule.java:41-44}). */
	private static void floor(JsonNode floor) {
		if (floor.isMissingNode()) {
			return;
		}
		boolean whole = floor.isNumber() && floor.decimalValue().stripTrailingZeros().scale() <= 0;
		if (!whole || (floor.decimalValue().signum() != 0 && floor.decimalValue().compareTo(HUNDRED.negate()) != 0)) {
			throw invalid("answerKey.floor es 0 o -100.");
		}
	}

	private static String id(JsonNode node, String name) {
		if (!node.isString() || !ID.matcher(node.stringValue()).matches()) {
			throw invalid(name + " es un identificador de 1 a 40 caracteres de a-z, 0-9, - y _.");
		}
		return node.stringValue();
	}

	private static String text(JsonNode node, String name, int min, int max) {
		if (!node.isString()) {
			throw invalid(name + " es un texto.");
		}
		int length = length(node.stringValue());
		if (length < min || length > max) {
			throw invalid(name + " tiene de " + min + " a " + max + " caracteres.");
		}
		return node.stringValue();
	}

	private static boolean bool(JsonNode node, String name) {
		if (!node.isBoolean()) {
			throw invalid(name + " es true o false.");
		}
		return node.booleanValue();
	}

	private static BigDecimal number(JsonNode node, String name) {
		if (!node.isNumber()) {
			throw invalid(name + " es un número.");
		}
		return node.decimalValue();
	}

	/** Un número de hasta 15 dígitos, de los que hasta 6 son decimales. */
	private static BigDecimal limited(JsonNode node, String name) {
		BigDecimal value = number(node, name).stripTrailingZeros();
		int digits = value.scale() < 0 ? value.precision() - value.scale() : value.precision();
		if (value.scale() > NUMBER_SCALE || digits > NUMBER_PRECISION) {
			throw invalid(name + " tiene hasta " + NUMBER_PRECISION + " dígitos y " + NUMBER_SCALE + " decimales.");
		}
		return value;
	}

	private static JsonNode present(JsonNode node, String name) {
		if (node == null || node.isNull() || node.isMissingNode()) {
			throw invalid("Falta " + name + ".");
		}
		return node;
	}

	private static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}

	/** Para los tests y el sorteo: los ids de una lista de opciones o elementos, en su orden. */
	public static List<String> orderedIds(JsonNode array) {
		List<String> ids = new ArrayList<>();
		for (JsonNode item : array) {
			ids.add(item.path("id").stringValue(""));
		}
		return ids;
	}
}
