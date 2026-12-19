package com.aulaquest.administration.domain;

import com.aulaquest.administration.domain.rules.ValueType;
import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Un parámetro del catálogo, con su regla y su valor de fábrica. El catálogo lo trae una migración:
 * la aplicación no lo cambia. Los JSON ({@code rules}, {@code defaultValue}) se guardan como texto
 * y los interpreta {@code application}.
 */
@Entity
@Immutable
@Table(name = "administration_parameter_definition")
@GlobalEntity("Es el catálogo de la plataforma: el mismo para todas las organizaciones.")
public class ParameterDefinition {

	@Id
	private String key;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private String description;

	@Column(name = "owner_module", nullable = false)
	private String ownerModule;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ParameterKind kind;

	@Enumerated(EnumType.STRING)
	@Column(name = "value_type", nullable = false)
	private ValueType valueType;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private String rules;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "default_value", nullable = false)
	private String defaultValue;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ParameterScope scope;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ParameterStatus status;

	protected ParameterDefinition() {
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

	public String ownerModule() {
		return ownerModule;
	}

	public ParameterKind kind() {
		return kind;
	}

	public ValueType valueType() {
		return valueType;
	}

	/** La regla, en el JSON que lee {@code ValueRule.of}. */
	public String rulesJson() {
		return rules;
	}

	public String defaultValueJson() {
		return defaultValue;
	}

	public ParameterScope scope() {
		return scope;
	}

	/** Los de alcance plataforma no se cambian desde una organización. */
	public boolean editableByOrganization() {
		return scope == ParameterScope.ORGANIZATION;
	}
}
