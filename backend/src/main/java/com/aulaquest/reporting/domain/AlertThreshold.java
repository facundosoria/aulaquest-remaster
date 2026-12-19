package com.aulaquest.reporting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.reporting.domain.alert.ThresholdSettings;
import com.aulaquest.reporting.domain.alert.ThresholdTarget;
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
 * Un rango para un indicador, de una cohorte o de todas las activas de la organización. El indicador
 * y la cohorte no cambian ({@link ThresholdTarget}); el rango, la duración y si está prendido, sí.
 * Borrarlo es lógico: queda con {@code deletedAt} y apagado.
 *
 * <p>{@code updatedAt} es también su versión: la ventana de la duración la guarda para saber si el
 * umbral cambió desde que empezó a contar.
 */
@Entity
@Table(name = "reporting_alert_threshold")
public class AlertThreshold {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private Indicator indicator;

	/** {@code null}: todas las cohortes activas. */
	@Column(name = "cohort_id", updatable = false)
	private UUID cohortId;

	@Column(name = "min_value")
	private BigDecimal minValue;

	@Column(name = "max_value")
	private BigDecimal maxValue;

	@Column(nullable = false)
	private boolean enabled;

	@Column(name = "duration_minutes")
	private Integer durationMinutes;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	protected AlertThreshold() {
	}

	public AlertThreshold(ThresholdSettings settings, UUID cohortId, boolean enabled, Instant now) {
		this.indicator = settings.indicator();
		this.cohortId = cohortId;
		apply(settings);
		this.enabled = enabled;
		this.createdAt = Instants.micros(now);
		this.updatedAt = this.createdAt;
	}

	/**
	 * Cambia el rango y la duración, y si está prendido. Cualquier cambio reinicia la cuenta de la
	 * duración, porque cambia {@code updatedAt}.
	 *
	 * @param enabled {@code null}: queda como estaba
	 */
	public void update(ThresholdSettings settings, Boolean enabled, Instant now) {
		if (settings.indicator() != indicator) {
			throw new IllegalArgumentException("El indicador de un umbral no se cambia");
		}
		apply(settings);
		if (enabled != null) {
			this.enabled = enabled;
		}
		this.updatedAt = Instants.micros(now);
	}

	/** Lo borra (queda guardado, apagado y con la fecha). */
	public void delete(Instant now) {
		this.enabled = false;
		this.deletedAt = Instants.micros(now);
		this.updatedAt = this.deletedAt;
	}

	private void apply(ThresholdSettings settings) {
		this.minValue = settings.minValue();
		this.maxValue = settings.maxValue();
		this.durationMinutes = settings.durationMinutes();
	}

	/** El rango y la duración, revisados otra vez: lo que viene de la base cumple las mismas reglas. */
	public ThresholdSettings settings() {
		return new ThresholdSettings(indicator, minValue, maxValue, durationMinutes);
	}

	public ThresholdTarget target() {
		return new ThresholdTarget(indicator, cohortId);
	}

	/** Se evalúa si está prendido y no se borró. */
	public boolean evaluable() {
		return enabled && deletedAt == null;
	}

	public UUID id() {
		return id;
	}

	public Indicator indicator() {
		return indicator;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public BigDecimal minValue() {
		return minValue;
	}

	public BigDecimal maxValue() {
		return maxValue;
	}

	public boolean enabled() {
		return enabled;
	}

	public Integer durationMinutes() {
		return durationMinutes;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}

	public boolean deleted() {
		return deletedAt != null;
	}
}
