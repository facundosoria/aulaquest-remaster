package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Set;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/**
 * Opción múltiple, como el viejo ({@code th/grading/impl/MultipleChoiceCorrector.java:82-109}). {@code SINGLE}:
 * 1 si marcó solo la correcta; si no, el piso. {@code WEIGHTED}: la suma de los pesos marcados sobre la suma
 * de los positivos de la clave (con 33,33 en tres correctas, marcarlas todas vale 1), entre el piso y 1, con
 * cuatro decimales. Sin nada marcado, 0: el piso castiga el error, no la pregunta en blanco.
 */
public final class MultipleChoiceCorrector implements Corrector {

	private static final BigDecimal PERCENT = BigDecimal.valueOf(100);
	private static final int FRACTION_SCALE = 4;

	@Override
	public QuestionType type() {
		return QuestionType.MULTIPLE_CHOICE;
	}

	@Override
	public BigDecimal score(JsonNode key, JsonNode answer) {
		if (answer == null || !answer.isObject() || key == null || !key.isObject()) {
			return BigDecimal.ZERO;
		}
		Set<String> selected = selected(answer.path("selected"));
		if (selected.isEmpty()) {
			return BigDecimal.ZERO;
		}
		BigDecimal floor = Floor.of(key);
		return switch (key.path("mode").stringValue("")) {
			case "SINGLE" -> single(key, selected, floor);
			case "WEIGHTED" -> weighted(key.path("weights"), selected, floor);
			default -> BigDecimal.ZERO;
		};
	}

	private static BigDecimal single(JsonNode key, Set<String> selected, BigDecimal floor) {
		JsonNode correct = key.path("correct");
		if (!correct.isString()) {
			return BigDecimal.ZERO;
		}
		return selected.equals(Set.of(correct.stringValue())) ? BigDecimal.ONE : floor;
	}

	private static BigDecimal weighted(JsonNode weights, Set<String> selected, BigDecimal floor) {
		BigDecimal sum = BigDecimal.ZERO;
		for (String id : selected) {
			JsonNode weight = weights.path(id);
			if (weight.isNumber()) {
				sum = sum.add(weight.decimalValue());
			}
		}
		BigDecimal fraction = sum.divide(positiveTotal(weights), FRACTION_SCALE, RoundingMode.HALF_UP);
		return fraction.max(floor).min(BigDecimal.ONE);
	}

	/** La suma de los pesos positivos; 100 si no hay ninguno, para no dividir por cero. */
	private static BigDecimal positiveTotal(JsonNode weights) {
		BigDecimal total = BigDecimal.ZERO;
		for (JsonNode weight : weights.values()) {
			if (weight.isNumber() && weight.decimalValue().signum() > 0) {
				total = total.add(weight.decimalValue());
			}
		}
		return total.signum() > 0 ? total : PERCENT;
	}

	private static Set<String> selected(JsonNode array) {
		Set<String> ids = new HashSet<>();
		if (array.isArray()) {
			for (JsonNode id : array) {
				if (id.isString()) {
					ids.add(id.stringValue());
				}
			}
		}
		return ids;
	}
}
