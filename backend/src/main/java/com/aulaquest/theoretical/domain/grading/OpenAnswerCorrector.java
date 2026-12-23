package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** La abierta no se corrige sola: 0 hasta que un profesor le ponga puntos ({@code th/models/ItemType.java:98-102}). */
public final class OpenAnswerCorrector implements Corrector {

	@Override
	public QuestionType type() {
		return QuestionType.OPEN_ANSWER;
	}

	@Override
	public BigDecimal score(JsonNode key, JsonNode answer) {
		return BigDecimal.ZERO;
	}
}
