package com.aulaquest.theoretical.api.dto;

import java.math.BigDecimal;
import java.util.List;

import com.aulaquest.theoretical.domain.rules.GradingRules;

/** Todas las abiertas respondidas del intento, de una vez. */
public record GradingRequest(List<Score> scores) {

	public record Score(BigDecimal position, BigDecimal points, String feedback) {
	}

	public List<GradingRules.Score> input() {
		return scores == null ? null : scores.stream()
				.map(s -> s == null ? null : new GradingRules.Score(s.position(), s.points(), s.feedback())).toList();
	}
}
