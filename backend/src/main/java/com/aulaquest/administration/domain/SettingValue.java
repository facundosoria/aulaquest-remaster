package com.aulaquest.administration.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** El valor que una organización le dio a un ajuste. Sin esta fila vale el de fábrica (versión 1). */
@Entity
@Table(name = "administration_setting_value")
public class SettingValue {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false, updatable = false)
	private String key;

	/** Un logo borrado es el JSON {@code null}, no una columna vacía. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private String value;

	@Column(nullable = false)
	private int version;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected SettingValue() {
	}

	/** El primer cambio de la organización sobre este ajuste: la versión 2. */
	public SettingValue(String key, String valueJson, UUID by, Instant now) {
		this.key = key;
		this.value = valueJson;
		this.version = ParameterValue.FACTORY_VERSION + 1;
		this.updatedBy = by;
		this.updatedAt = now;
	}

	public void change(String valueJson, UUID by, Instant now) {
		this.value = valueJson;
		this.version++;
		this.updatedBy = by;
		this.updatedAt = now;
	}

	public String key() {
		return key;
	}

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
