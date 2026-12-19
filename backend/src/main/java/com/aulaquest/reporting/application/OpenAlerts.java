package com.aulaquest.reporting.application;

import java.math.BigDecimal;
import java.time.Instant;

import com.aulaquest.reporting.domain.Alert;
import com.aulaquest.reporting.domain.AlertThreshold;
import com.aulaquest.reporting.domain.alert.AlertStatus;
import com.aulaquest.reporting.domain.port.Alerts;
import org.springframework.stereotype.Component;

/** Cierra las alertas abiertas de un umbral que se apaga o se borra, como el sistema viejo. */
@Component
class OpenAlerts {

	private final Alerts alerts;

	OpenAlerts(Alerts alerts) {
		this.alerts = alerts;
	}

	/** Con la fila del umbral bloqueada. */
	void resolveAll(AlertThreshold threshold, String details, Instant now) {
		for (Alert alert : alerts.findByThresholdIdAndStatus(threshold.id(), AlertStatus.ACTIVE)) {
			BigDecimal last = alert.currentValue();
			alert.resolve(last, details, now);
			alerts.saveAndFlush(alert);
		}
	}
}
