package com.aulaquest.theoretical.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Una composición entera: si se mezcla, sus entradas (con su grupo, si sale por sorteo) y sus grupos. */
public record CompositionInput(boolean shuffleQuestions, List<Entry> entries, List<Pool> pools) {

	public record Entry(UUID questionId, BigDecimal points, String pool) {
	}

	public record Pool(String key, int drawCount) {
	}
}
