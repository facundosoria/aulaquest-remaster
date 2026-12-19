package com.aulaquest.reporting.application;

import java.math.BigDecimal;
import java.util.UUID;

import com.aulaquest.reporting.domain.risk.Indicator;

/**
 * Lo que se pide para crear o cambiar un umbral. Al cambiarlo, el indicador y la cohorte pueden venir
 * iguales o no venir; el mínimo y el máximo se reemplazan (el que no viene queda sin valor); la
 * duración que no viene queda como estaba.
 *
 * @param cohortId al crear, {@code null} es todas las cohortes activas; al cambiar, que no vino
 * @param enabled {@code null}: prendido al crear, como estaba al cambiar
 * @param durationMinutes {@code null}: sin duración al crear, como estaba al cambiar
 */
public record ThresholdInput(Indicator indicator, UUID cohortId, BigDecimal minValue, BigDecimal maxValue,
		Boolean enabled, Integer durationMinutes) {
}
