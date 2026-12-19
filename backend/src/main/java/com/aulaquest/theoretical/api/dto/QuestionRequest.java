package com.aulaquest.theoretical.api.dto;

import com.aulaquest.theoretical.application.QuestionInput;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Una pregunta: la forma de {@code payload} y {@code answerKey} depende del tipo (lista de lo permitido). */
public record QuestionRequest(QuestionType type, String statement, JsonNode payload, JsonNode answerKey) {

	public QuestionInput input() {
		return new QuestionInput(type, statement, payload, answerKey);
	}
}
