package com.aulaquest.reporting.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.reporting.domain.AlertThreshold;
import com.aulaquest.reporting.domain.risk.Indicator;

/** Un umbral, para afuera del módulo. */
public record ThresholdView(UUID id, Indicator indicator, UUID cohortId, BigDecimal minValue, BigDecimal maxValue,
		boolean enabled, Integer durationMinutes, Instant createdAt, Instant updatedAt) {

	static ThresholdView of(AlertThreshold threshold) {
		return new ThresholdView(threshold.id(), threshold.indicator(), threshold.cohortId(), threshold.minValue(),
				threshold.maxValue(), threshold.enabled(), threshold.durationMinutes(), threshold.createdAt(),
				threshold.updatedAt());
	}
}
