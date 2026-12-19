package com.aulaquest.theoretical.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.theoretical.application.CompositionDetails;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** La composición con la versión, el enunciado y la clave de cada pregunta. Solo para el personal. */
public record CompositionResponse(UUID challengeId, boolean shuffleQuestions, boolean frozen, Instant frozenAt,
		List<Entry> entries, List<Pool> pools, Instant updatedAt) {

	public record Entry(int position, UUID questionId, int versionNumber, QuestionType type, String statement,
			BigDecimal points, String pool, JsonNode payload, JsonNode answerKey) {
	}

	public record Pool(String key, int drawCount) {
	}

	public static CompositionResponse of(CompositionDetails details) {
		return new CompositionResponse(details.challengeId(), details.shuffleQuestions(), details.frozen(),
				details.frozenAt(),
				details.entries().stream().map(e -> new Entry(e.position(), e.questionId(), e.versionNumber(), e.type(),
						e.statement(), e.points(), e.pool(), e.payload(), e.answerKey())).toList(),
				details.pools().stream().map(p -> new Pool(p.key(), p.drawCount())).toList(), details.updatedAt());
	}
}
