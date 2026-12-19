package com.aulaquest.administration.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.administration.application.ParameterChangeView;

/** Una versión del historial. La 1 es el valor de fábrica: sin anterior, motivo, quién ni cuándo. */
public record ParameterChangeResponse(int version, Object value, Object previousValue, String reason, UUID changedBy,
		Instant changedAt) {

	public static ParameterChangeResponse of(ParameterChangeView view) {
		return new ParameterChangeResponse(view.version(), view.value(), view.previousValue(), view.reason(),
				view.changedBy(), view.changedAt());
	}
}
