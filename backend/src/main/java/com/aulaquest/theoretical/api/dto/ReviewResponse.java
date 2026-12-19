package com.aulaquest.theoretical.api.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.aulaquest.theoretical.application.AttemptContentService;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.JsonNode;

/** La revisión de un intento. {@code earned} y {@code answerKey} solo viajan con la corrección visible o al personal. */
public record ReviewResponse(UUID attemptId, boolean correctionVisible, List<Question> questions) {

	public record Question(int position, QuestionType type, String statement, BigDecimal points, JsonNode payload,
			JsonNode answer, @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal earned,
			@JsonInclude(JsonInclude.Include.NON_NULL) JsonNode answerKey) {
	}

	public static ReviewResponse of(AttemptContentService.Review review) {
		return new ReviewResponse(review.attemptId(), review.correctionVisible(), review.questions().stream()
				.map(q -> new Question(q.position(), q.type(), q.statement(), q.points(), q.payload(), q.answer(),
						q.earned(), q.answerKey()))
				.toList());
	}
}
