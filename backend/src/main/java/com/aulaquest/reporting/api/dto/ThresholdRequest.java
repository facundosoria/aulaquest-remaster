package com.aulaquest.reporting.api.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.aulaquest.reporting.application.ThresholdInput;
import com.aulaquest.reporting.domain.alert.ThresholdSettings;
import com.aulaquest.reporting.domain.risk.Indicator;

/**
 * Crear o cambiar un umbral. Al cambiarlo, {@code indicator} y {@code cohortId} no hacen falta (y si
 * vienen, tienen que ser los mismos); el mínimo y el máximo se reemplazan; la duración y
 * {@code enabled} que no vienen quedan como estaban.
 *
 * @param cohortId al crear, {@code null} es todas las cohortes activas; al cambiar, que no vino
 * @param enabled {@code null}: prendido al crear, como estaba al cambiar
 * @param durationMinutes de 15 en 15; {@code null}: al crear, avisa en la primera evaluación fuera de
 *     rango; al cambiar, queda como estaba. Llega como número y no como entero para que {@code 15.5}
 *     sea 400 y no 15 ({@link ThresholdSettings#durationMinutes(BigDecimal)})
 */
public record ThresholdRequest(Indicator indicator, UUID cohortId, BigDecimal minValue, BigDecimal maxValue,
		Boolean enabled, BigDecimal durationMinutes) {

	public ThresholdInput input() {
		return new ThresholdInput(indicator, cohortId, minValue, maxValue, enabled,
				ThresholdSettings.durationMinutes(durationMinutes));
	}
}
