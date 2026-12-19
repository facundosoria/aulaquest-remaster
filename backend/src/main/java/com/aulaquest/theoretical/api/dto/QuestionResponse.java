package com.aulaquest.theoretical.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.theoretical.application.QuestionDetails;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Una pregunta del banco en su versión vigente, con la clave. Solo para el personal. */
public record QuestionResponse(UUID id, UUID cohortId, QuestionType type, int versionNumber, String statement,
		JsonNode payload, JsonNode answerKey, UUID authorId, Instant updatedAt) {

	public static QuestionResponse of(QuestionDetails question) {
		return new QuestionResponse(question.id(), question.cohortId(), question.type(), question.versionNumber(),
				question.statement(), question.payload(), question.answerKey(), question.authorId(), question.updatedAt());
	}
}
