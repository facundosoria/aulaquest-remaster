package com.aulaquest.reporting.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.reporting.domain.alert.ThresholdEvaluation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * La ventana de un umbral con duración: desde cuándo el indicador de una cohorte está fuera de rango,
 * y con qué versión del umbral empezó a contar. Se borra cuando vuelve al rango.
 */
@Entity
@Table(name = "reporting_alert_breach")
public class AlertBreach {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "threshold_id", nullable = false, updatable = false)
	private UUID thresholdId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "breach_since", nullable = false)
	private Instant breachSince;

	@Column(name = "threshold_updated_at", nullable = false)
	private Instant thresholdUpdatedAt;

	protected AlertBreach() {
	}

	public AlertBreach(AlertThreshold threshold, UUID cohortId, Instant now) {
		this.thresholdId = Objects.requireNonNull(threshold.id());
		this.cohortId = Objects.requireNonNull(cohortId);
		restart(threshold, now);
	}

	/** Vuelve a contar desde ahora, con la versión actual del umbral. */
	public void restart(AlertThreshold threshold, Instant now) {
		this.breachSince = Instants.micros(now);
		this.thresholdUpdatedAt = threshold.updatedAt();
	}

	public ThresholdEvaluation.Window window() {
		return new ThresholdEvaluation.Window(breachSince, thresholdUpdatedAt);
	}
}
