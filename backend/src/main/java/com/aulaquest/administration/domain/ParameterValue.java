package com.aulaquest.administration.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/**
 * El valor que una organización le dio a un parámetro. Sin esta fila vale el de fábrica, que es la
 * versión 1. La fila no se borra al volver a fábrica: queda sin valor propio y la versión sigue
 * contando, así el historial no repite versiones.
 */
@Entity
@Table(name = "administration_parameter_value")
public class ParameterValue {

	/** El valor de fábrica es la versión 1 de cada organización. */
	public static final int FACTORY_VERSION = 1;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false, updatable = false)
	private String key;

	/** {@code null}: volvió a fábrica. */
	@JdbcTypeCode(SqlTypes.JSON)
	private String value;

	@Column(nullable = false)
	private int version;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected ParameterValue() {
	}

	/** El primer cambio de la organización sobre este parámetro: la versión 2. */
	public ParameterValue(String key, String valueJson, UUID by, Instant now) {
		this.key = key;
		this.value = valueJson;
		this.version = FACTORY_VERSION + 1;
		this.updatedBy = by;
		this.updatedAt = now;
	}

	/** Guardar el mismo valor también es un cambio: la versión sube igual. */
	public void change(String valueJson, UUID by, Instant now) {
		this.value = valueJson;
		bump(by, now);
	}

	/** Borra el valor propio. Sin valor propio no hay nada que volver: 409. */
	public void backToFactory(UUID by, Instant now) {
		if (!hasOwnValue()) {
			throw new ProblemException(ProblemType.CONFLICT, "El parámetro ya tiene el valor de fábrica.");
		}
		this.value = null;
		bump(by, now);
	}

	private void bump(UUID by, Instant now) {
		this.version++;
		this.updatedBy = by;
		this.updatedAt = now;
	}

	public boolean hasOwnValue() {
		return value != null;
	}

	public String key() {
		return key;
	}

	/** El JSON del valor propio, o {@code null} si no tiene. */
	public String valueJson() {
		return value;
	}

	public int version() {
		return version;
	}

	public UUID updatedBy() {
		return updatedBy;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
