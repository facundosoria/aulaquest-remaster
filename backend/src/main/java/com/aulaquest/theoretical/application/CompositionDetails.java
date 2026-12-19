package com.aulaquest.theoretical.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Una composición con la versión, el enunciado y la clave de cada pregunta: es la vista del personal. */
public record CompositionDetails(UUID challengeId, boolean shuffleQuestions, boolean frozen, Instant frozenAt,
		List<Entry> entries, List<Pool> pools, Instant updatedAt) {

	public record Entry(int position, UUID questionId, int versionNumber, QuestionType type, String statement,
			BigDecimal points, String pool, JsonNode payload, JsonNode answerKey) {
	}

	public record Pool(String key, int drawCount) {
	}
}
