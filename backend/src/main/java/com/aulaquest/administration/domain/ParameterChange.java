package com.aulaquest.administration.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** Una fila del historial de un parámetro: una por versión, desde la 2. No se modifica. */
@Entity
@Immutable
@Table(name = "administration_parameter_change")
public class ParameterChange {

	/** El motivo que queda al volver a fábrica. */
	public static final String OVERRIDE_REMOVED = "OVERRIDE_REMOVED";
	public static final int MAX_REASON = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false)
	private String key;

	@Column(nullable = false)
	private int version;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private String value;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "previous_value", nullable = false)
	private String previousValue;

	@Column(nullable = false)
	private String reason;

	@Column(name = "changed_by", nullable = false)
	private UUID changedBy;

	@Column(name = "changed_at", nullable = false)
	private Instant changedAt;

	protected ParameterChange() {
	}

	/**
	 * @param value el valor que quedó vigente con esta versión (el de fábrica, si volvió a fábrica)
	 * @param reason sin motivo se guarda vacío
	 */
	public ParameterChange(String key, int version, String value, String previousValue, String reason, UUID by,
			Instant at) {
		if (version <= ParameterValue.FACTORY_VERSION) {
			throw new IllegalArgumentException("La versión 1 es la de fábrica y no tiene fila: " + version);
		}
		if (reason != null && reason.length() > MAX_REASON) {
			throw new IllegalArgumentException("Motivo de más de " + MAX_REASON + " caracteres");
		}
		this.key = key;
		this.version = version;
		this.value = value;
		this.previousValue = previousValue;
		this.reason = reason == null ? "" : reason;
		this.changedBy = by;
		this.changedAt = at;
	}

	public String key() {
		return key;
	}

	public int version() {
		return version;
	}

	public String valueJson() {
		return value;
	}

	public String previousValueJson() {
		return previousValue;
	}

	public String reason() {
		return reason;
	}

	public UUID changedBy() {
		return changedBy;
	}

	public Instant changedAt() {
		return changedAt;
	}
}
