package com.aulaquest.administration.domain;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Un ajuste de la organización ({@code SYS-*}) y su valor de fábrica. Lo trae una migración. */
@Entity
@Immutable
@Table(name = "administration_setting_definition")
@GlobalEntity("Es el catálogo de la plataforma: el mismo para todas las organizaciones.")
public class SettingDefinition {

	@Id
	private String key;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private String description;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "default_value", nullable = false)
	private String defaultValue;

	protected SettingDefinition() {
	}

	public String key() {
		return key;
	}

	public String name() {
		return name;
	}

	public String description() {
		return description;
	}

	public String defaultValueJson() {
		return defaultValue;
	}
}
