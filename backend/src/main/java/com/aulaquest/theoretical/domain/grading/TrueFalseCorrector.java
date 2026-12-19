package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Verdadero o falso: 1 o el piso; un {@code "true"} de texto no cuenta ({@code th/grading/impl/TrueFalseCorrector.java:45-53}). */
public final class TrueFalseCorrector implements Corrector {

	@Override
	public QuestionType type() {
		return QuestionType.TRUE_FALSE;
	}

	@Override
	public BigDecimal score(JsonNode key, JsonNode answer) {
		if (answer == null || !answer.isObject() || key == null) {
			return BigDecimal.ZERO;
		}
		JsonNode value = answer.path("value");
		JsonNode correct = key.path("value");
		if (!value.isBoolean() || !correct.isBoolean()) {
			return BigDecimal.ZERO;
		}
		return value.booleanValue() == correct.booleanValue() ? BigDecimal.ONE : Floor.of(key);
	}
}
