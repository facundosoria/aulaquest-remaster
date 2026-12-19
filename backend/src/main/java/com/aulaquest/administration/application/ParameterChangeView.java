package com.aulaquest.administration.application;

import java.time.Instant;
import java.util.UUID;

/**
 * Una versión de un parámetro. La versión 1 es el valor de fábrica: no tiene anterior, ni motivo,
 * ni quién ni cuándo.
 */
public record ParameterChangeView(int version, Object value, Object previousValue, String reason, UUID changedBy,
		Instant changedAt) {
}
