package com.aulaquest.reporting.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.reporting.domain.Alert;
import com.aulaquest.reporting.domain.alert.AlertStatus;
import com.aulaquest.reporting.domain.risk.Indicator;

/** Una alerta, para afuera del módulo. */
public record AlertView(UUID id, UUID thresholdId, Indicator indicator, UUID cohortId, BigDecimal currentValue,
		AlertStatus status, Instant triggeredAt, Instant resolvedAt, String details) {

	static AlertView of(Alert alert) {
		return new AlertView(alert.id(), alert.thresholdId(), alert.indicator(), alert.cohortId(), alert.currentValue(),
				alert.status(), alert.triggeredAt(), alert.resolvedAt(), alert.details());
	}
}
