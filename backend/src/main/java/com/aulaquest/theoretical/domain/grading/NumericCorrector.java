package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Numérica: {@code |respuesta − valor| ≤ tolerancia}, todo o nada ({@code th/grading/impl/NumericCorrector.java:53-54}). */
public final class NumericCorrector implements Corrector {

	@Override
	public QuestionType type() {
		return QuestionType.NUMERIC;
	}

	@Override
	public BigDecimal score(JsonNode key, JsonNode answer) {
		if (answer == null || !answer.isObject() || key == null) {
			return BigDecimal.ZERO;
		}
		JsonNode value = answer.path("value");
		JsonNode expected = key.path("value");
		JsonNode tolerance = key.path("tolerance");
		if (!value.isNumber() || !expected.isNumber() || !tolerance.isNumber()) {
			return BigDecimal.ZERO;
		}
		BigDecimal difference = value.decimalValue().subtract(expected.decimalValue()).abs();
		return difference.compareTo(tolerance.decimalValue()) <= 0 ? BigDecimal.ONE : BigDecimal.ZERO;
	}
}
