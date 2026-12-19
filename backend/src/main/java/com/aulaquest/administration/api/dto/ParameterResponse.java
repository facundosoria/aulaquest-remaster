package com.aulaquest.administration.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.administration.application.ParameterView;
import com.aulaquest.administration.domain.ParameterKind;
import com.aulaquest.administration.domain.ParameterScope;
import com.aulaquest.administration.domain.rules.ValueType;

/** Un parámetro con su valor vigente. {@code value} viaja como el JSON que es: número, texto, objeto o lista. */
public record ParameterResponse(String key, String name, String description, ParameterKind kind, ValueType valueType,
		ParameterScope scope, boolean editable, Object value, int version, Instant updatedAt, UUID updatedBy) {

	public static ParameterResponse of(ParameterView view) {
		return new ParameterResponse(view.key(), view.name(), view.description(), view.kind(), view.valueType(),
				view.scope(), view.editable(), view.value(), view.version(), view.updatedAt(), view.updatedBy());
	}
}
