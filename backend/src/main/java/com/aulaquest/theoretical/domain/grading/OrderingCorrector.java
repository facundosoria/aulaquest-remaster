package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Ordenar: todo o nada, por identificador ({@code th/grading/impl/OrderingCorrector.java:12-18}). */
public final class OrderingCorrector implements Corrector {

	@Override
	public QuestionType type() {
		return QuestionType.ORDERING;
	}

	@Override
	public BigDecimal score(JsonNode key, JsonNode answer) {
		if (answer == null || !answer.isObject() || key == null) {
			return BigDecimal.ZERO;
		}
		Optional<List<String>> given = strings(answer.path("order"));
		Optional<List<String>> expected = strings(key.path("order"));
		boolean hit = given.isPresent() && expected.isPresent() && !expected.get().isEmpty()
				&& given.get().equals(expected.get());
		return hit ? BigDecimal.ONE : BigDecimal.ZERO;
	}

	private static Optional<List<String>> strings(JsonNode node) {
		if (!node.isArray()) {
			return Optional.empty();
		}
		List<String> values = new ArrayList<>();
		for (JsonNode element : node) {
			if (!element.isString()) {
				return Optional.empty();
			}
			values.add(element.stringValue());
		}
		return Optional.of(values);
	}
}
