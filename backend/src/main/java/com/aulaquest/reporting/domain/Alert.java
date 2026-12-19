package com.aulaquest.reporting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.reporting.domain.alert.AlertStatus;
import com.aulaquest.reporting.domain.risk.Indicator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Un indicador de una cohorte que salió del rango de un umbral. Mientras está abierta sigue cada
 * medición; se cierra sola cuando vuelve al rango, o la cierra un administrador. Cerrada no vuelve a
 * abrirse: si el indicador sigue afuera, la próxima evaluación abre otra.
 *
 * <p>Quien la abre, la cambia o la cierra tiene bloqueada la fila de su umbral: dos evaluaciones, o
 * una evaluación y un cierre a mano, no se pisan.
 */
@Entity
@Table(name = "reporting_alert")
public class Alert {

	/** El largo de la columna. */
	public static final int MAX_DETAILS = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "threshold_id", nullable = false, updatable = false)
	private UUID thresholdId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private Indicator indicator;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "current_value", nullable = false)
	private BigDecimal currentValue;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AlertStatus status;

	@Column(name = "triggered_at", nullable = false, updatable = false)
	private Instant triggeredAt;

	@Column(name = "resolved_at")
	private Instant resolvedAt;

	@Column(nullable = false)
	private String details;

	protected Alert() {
	}

	public Alert(AlertThreshold threshold, UUID cohortId, BigDecimal value, String details, Instant now) {
		this.thresholdId = Objects.requireNonNull(threshold.id());
		this.indicator = threshold.indicator();
		this.cohortId = Objects.requireNonNull(cohortId);
		this.currentValue = Objects.requireNonNull(value);
		this.status = AlertStatus.ACTIVE;
		this.triggeredAt = Instants.micros(now);
		this.details = checked(details);
	}

	/** Sigue fuera de rango: el valor nuevo. */
	public void measured(BigDecimal value, String details) {
		requireOpen();
		this.currentValue = Objects.requireNonNull(value);
		this.details = checked(details);
	}

	/** Volvió al rango, o la cerró un administrador. */
	public void resolve(BigDecimal value, String details, Instant now) {
		requireOpen();
		this.currentValue = Objects.requireNonNull(value);
		this.status = AlertStatus.RESOLVED;
		this.resolvedAt = Instants.micros(now);
		this.details = checked(details);
	}

	public boolean open() {
		return status == AlertStatus.ACTIVE;
	}

	private void requireOpen() {
		if (!open()) {
			throw new IllegalStateException("Una alerta cerrada no cambia");
		}
	}

	private static String checked(String details) {
		if (details == null || details.isBlank() || details.length() > MAX_DETAILS) {
			throw new IllegalArgumentException("El detalle de una alerta lleva de 1 a " + MAX_DETAILS + " caracteres");
		}
		return details;
	}

	public UUID id() {
		return id;
	}

	public UUID thresholdId() {
		return thresholdId;
	}

	public Indicator indicator() {
		return indicator;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public BigDecimal currentValue() {
		return currentValue;
	}

	public AlertStatus status() {
		return status;
	}

	public Instant triggeredAt() {
		return triggeredAt;
	}

	public Instant resolvedAt() {
		return resolvedAt;
	}

	public String details() {
		return details;
	}
}
