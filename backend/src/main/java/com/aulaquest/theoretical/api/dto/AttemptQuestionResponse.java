package com.aulaquest.theoretical.api.dto;

import java.math.BigDecimal;

import com.aulaquest.theoretical.application.AttemptQuestionView;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/**
 * Una pregunta del intento abierto, como la ve el alumno. No tiene dónde poner la clave ni lo obtenido: esos
 * campos no existen en este registro.
 */
public record AttemptQuestionResponse(int position, QuestionType type, String statement, BigDecimal points,
		JsonNode payload, JsonNode answer) {

	public static AttemptQuestionResponse of(AttemptQuestionView view) {
		return new AttemptQuestionResponse(view.position(), view.type(), view.statement(), view.points(), view.payload(),
				view.answer());
	}
}
