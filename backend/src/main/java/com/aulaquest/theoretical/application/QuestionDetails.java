package com.aulaquest.theoretical.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Question;
import com.aulaquest.theoretical.domain.QuestionVersion;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Una pregunta del banco en su versión vigente, con la clave: es la vista del personal. */
public record QuestionDetails(UUID id, UUID cohortId, QuestionType type, int versionNumber, String statement,
		JsonNode payload, JsonNode answerKey, UUID authorId, Instant updatedAt) {

	static QuestionDetails of(Question question, QuestionVersion version) {
		return new QuestionDetails(question.id(), question.cohortId(), question.type(), version.number(),
				version.statement(), version.payload(), version.answerKey(), question.authorId(), question.updatedAt());
	}
}
