package com.aulaquest.theoretical.api.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.aulaquest.theoretical.application.CompositionInput;

/** La composición entera. {@code pool} es la clave de un grupo de {@code pools}, o nada si la pregunta va siempre. */
public record CompositionRequest(boolean shuffleQuestions, List<Entry> entries, List<Pool> pools) {

	public record Entry(UUID questionId, BigDecimal points, String pool) {
	}

	public record Pool(String key, int drawCount) {
	}

	public CompositionInput input() {
		return new CompositionInput(shuffleQuestions,
				entries == null ? null : entries.stream()
						.map(e -> new CompositionInput.Entry(e.questionId(), e.points(), e.pool())).toList(),
				pools == null ? null : pools.stream().map(p -> new CompositionInput.Pool(p.key(), p.drawCount())).toList());
	}
}
