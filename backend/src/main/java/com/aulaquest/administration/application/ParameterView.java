package com.aulaquest.administration.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.administration.domain.ParameterKind;
import com.aulaquest.administration.domain.ParameterScope;
import com.aulaquest.administration.domain.rules.ValueType;

/**
 * Un parámetro con su valor vigente en la organización.
 *
 * @param editable {@code false} en los de alcance plataforma: una organización no los cambia
 * @param updatedAt {@code null} mientras tenga el valor de fábrica sin haber cambiado nunca
 * @param updatedBy la cuenta que hizo el último cambio; {@code null} igual que {@code updatedAt}
 */
public record ParameterView(String key, String name, String description, ParameterKind kind, ValueType valueType,
		ParameterScope scope, boolean editable, Object value, int version, Instant updatedAt, UUID updatedBy) {
}
