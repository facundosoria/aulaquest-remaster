package com.aulaquest.reporting.application;

import java.math.BigDecimal;
import java.util.UUID;

import com.aulaquest.reporting.domain.risk.Indicator;

/**
 * Lo que se pide para crear o cambiar un umbral. Al cambiarlo, el indicador y la cohorte pueden venir
 * iguales o no venir; el rango y la duración se reemplazan (lo que no viene queda sin valor).
 *
 * @param cohortId {@code null}: todas las cohortes activas
 * @param enabled {@code null}: prendido al crear, como estaba al cambiar
 */
public record ThresholdInput(Indicator indicator, UUID cohortId, BigDecimal minValue, BigDecimal maxValue,
		Boolean enabled, Integer durationMinutes) {
}
