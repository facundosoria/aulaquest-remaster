package com.aulaquest.reporting.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.reporting.application.AlertView;
import com.aulaquest.reporting.domain.alert.AlertStatus;
import com.aulaquest.reporting.domain.risk.Indicator;

/** Una alerta. {@code resolvedAt} es {@code null} mientras está abierta. */
public record AlertResponse(UUID id, UUID thresholdId, Indicator indicator, UUID cohortId, BigDecimal currentValue,
		AlertStatus status, Instant triggeredAt, Instant resolvedAt, String details) {

	public static AlertResponse of(AlertView view) {
		return new AlertResponse(view.id(), view.thresholdId(), view.indicator(), view.cohortId(), view.currentValue(),
				view.status(), view.triggeredAt(), view.resolvedAt(), view.details());
	}
}
