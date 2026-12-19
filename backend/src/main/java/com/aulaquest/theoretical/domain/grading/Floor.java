package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;

import tools.jackson.databind.JsonNode;

/** El piso de la clave como fracción: -1 si {@code floor} es -100; 0 si no ({@code th/grading/ScoringRule.java:41-44}). */
final class Floor {

	private static final BigDecimal FULL_PENALTY = BigDecimal.valueOf(-100);

	private Floor() {
	}

	static BigDecimal of(JsonNode key) {
		JsonNode floor = key.path("floor");
		return floor.isNumber() && floor.decimalValue().compareTo(FULL_PENALTY) == 0 ? BigDecimal.ONE.negate()
				: BigDecimal.ZERO;
	}
}
