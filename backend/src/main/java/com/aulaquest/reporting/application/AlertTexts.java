package com.aulaquest.reporting.application;

import java.math.BigDecimal;

import com.aulaquest.reporting.domain.alert.ThresholdSettings;

/** El detalle de una alerta: qué valor tenía y contra qué rango. Nunca pasa de 500 caracteres. */
final class AlertTexts {

	static final String RESOLVED_BY_HAND = "Cerrada a mano por un administrador.";
	static final String THRESHOLD_DISABLED = "Cerrada porque se apagó el umbral.";
	static final String THRESHOLD_DELETED = "Cerrada porque se borró el umbral.";

	private AlertTexts() {
	}

	static String outOfRange(ThresholdSettings settings, BigDecimal value) {
		return settings.indicator().label() + ": " + value.toPlainString() + ", fuera del rango (" + range(settings) + ").";
	}

	static String backInRange(ThresholdSettings settings, BigDecimal value) {
		return settings.indicator().label() + ": " + value.toPlainString() + ", volvió al rango (" + range(settings)
				+ ").";
	}

	private static String range(ThresholdSettings settings) {
		if (settings.minValue() == null) {
			return "máximo " + settings.maxValue().toPlainString();
		}
		if (settings.maxValue() == null) {
			return "mínimo " + settings.minValue().toPlainString();
		}
		return "mínimo " + settings.minValue().toPlainString() + ", máximo " + settings.maxValue().toPlainString();
	}
}
