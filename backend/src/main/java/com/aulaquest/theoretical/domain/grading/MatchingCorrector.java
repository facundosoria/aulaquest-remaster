package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Map;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Emparejar: pares acertados sobre el total de la clave ({@code th/grading/impl/MatchingCorrector.java:66-70}). */
public final class MatchingCorrector implements Corrector {

	@Override
	public QuestionType type() {
		return QuestionType.MATCHING;
	}

	@Override
	public BigDecimal score(JsonNode key, JsonNode answer) {
		if (answer == null || !answer.isObject() || key == null) {
			return BigDecimal.ZERO;
		}
		JsonNode expected = key.path("pairs");
		JsonNode given = answer.path("pairs");
		if (!expected.isObject() || expected.isEmpty() || !given.isObject()) {
			return BigDecimal.ZERO;
		}
		int hits = 0;
		for (Map.Entry<String, JsonNode> pair : given.properties()) {
			JsonNode right = expected.path(pair.getKey());
			if (pair.getValue().isString() && right.isString() && right.stringValue().equals(pair.getValue().stringValue())) {
				hits++;
			}
		}
		return BigDecimal.valueOf(hits).divide(BigDecimal.valueOf(expected.size()), MathContext.DECIMAL64);
	}
}
