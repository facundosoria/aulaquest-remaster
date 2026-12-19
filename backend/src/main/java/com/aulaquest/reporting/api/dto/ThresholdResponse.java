package com.aulaquest.reporting.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.reporting.application.ThresholdView;
import com.aulaquest.reporting.domain.risk.Indicator;

public record ThresholdResponse(UUID id, Indicator indicator, UUID cohortId, BigDecimal minValue, BigDecimal maxValue,
		boolean enabled, Integer durationMinutes, Instant createdAt, Instant updatedAt) {

	public static ThresholdResponse of(ThresholdView view) {
		return new ThresholdResponse(view.id(), view.indicator(), view.cohortId(), view.minValue(), view.maxValue(),
				view.enabled(), view.durationMinutes(), view.createdAt(), view.updatedAt());
	}
}
