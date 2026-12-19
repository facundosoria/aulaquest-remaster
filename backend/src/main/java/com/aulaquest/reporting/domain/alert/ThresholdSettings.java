package com.aulaquest.reporting.domain.alert;

import java.math.BigDecimal;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.reporting.domain.risk.Indicator;

/**
 * Qué rango acepta un umbral y por cuánto tiempo tiene que estar afuera para avisar. Revisa todo al
 * crearse, como {@code AlertThresholdValidator.java} del sistema viejo: un umbral inválido no existe.
 *
 * @param minValue por debajo de esto está fuera de rango; {@code null} si no hay mínimo
 * @param maxValue por encima de esto está fuera de rango; {@code null} si no hay máximo
 * @param durationMinutes cuánto tiempo seguido tiene que estar fuera de rango para abrir la alerta;
 *     {@code null} abre en la primera evaluación
 */
public record ThresholdSettings(Indicator indicator, BigDecimal minValue, BigDecimal maxValue,
		Integer durationMinutes) {

	/** Un porcentaje no pasa de 100. */
	public static final BigDecimal MAX_PERCENT = BigDecimal.valueOf(100);
	/** Lo que entra en la columna ({@code numeric(10, 2)}, la misma del sistema viejo). */
	public static final BigDecimal MAX_VALUE = new BigDecimal("99999999.99");
	/** Los límites llevan hasta dos decimales: más se perdería al guardarlos. */
	public static final int MAX_DECIMALS = 2;
	/** La duración va de a 15 minutos, que es cada cuánto se evalúa. */
	public static final int DURATION_STEP = 15;
	public static final int MIN_DURATION = 15;
	/** Un año. El sistema viejo no tenía tope. */
	public static final int MAX_DURATION = 525_600;

	public ThresholdSettings {
		if (indicator == null) {
			throw invalid("El indicador es obligatorio.");
		}
		if (minValue == null && maxValue == null) {
			throw invalid("El umbral necesita un mínimo, un máximo o los dos.");
		}
		minValue = checked(indicator, minValue, "mínimo");
		maxValue = checked(indicator, maxValue, "máximo");
		if (minValue != null && maxValue != null && minValue.compareTo(maxValue) > 0) {
			throw invalid("El mínimo no puede ser mayor que el máximo.");
		}
		if (durationMinutes != null && (durationMinutes < MIN_DURATION || durationMinutes > MAX_DURATION
				|| durationMinutes % DURATION_STEP != 0)) {
			throw invalidDuration();
		}
	}

	/**
	 * La duración como llega de afuera: un número que tiene que ser entero. {@code 15.5} es 400, no 15
	 * (el JSON la convertiría a entero sin avisar). {@code 15.0} vale 15.
	 *
	 * @return {@code null} si no vino
	 */
	public static Integer durationMinutes(BigDecimal minutes) {
		if (minutes == null) {
			return null;
		}
		if (minutes.stripTrailingZeros().scale() > 0) {
			throw invalid("La duración va en minutos enteros.");
		}
		if (minutes.compareTo(BigDecimal.valueOf(MIN_DURATION)) < 0
				|| minutes.compareTo(BigDecimal.valueOf(MAX_DURATION)) > 0) {
			throw invalidDuration();
		}
		return minutes.intValueExact();
	}

	/** Si el valor queda afuera: menor que el mínimo o mayor que el máximo. En el borde está adentro. */
	public boolean outOfRange(BigDecimal value) {
		return minValue != null && value.compareTo(minValue) < 0 || maxValue != null && value.compareTo(maxValue) > 0;
	}

	private static BigDecimal checked(Indicator indicator, BigDecimal value, String name) {
		if (value == null) {
			return null;
		}
		if (value.signum() < 0) {
			throw invalid("El " + name + " no puede ser negativo.");
		}
		if (value.stripTrailingZeros().scale() > MAX_DECIMALS) {
			throw invalid("El " + name + " lleva hasta " + MAX_DECIMALS + " decimales.");
		}
		BigDecimal top = indicator.percentage() ? MAX_PERCENT : MAX_VALUE;
		if (value.compareTo(top) > 0) {
			throw invalid(indicator.percentage() ? "El " + name + " de un porcentaje no puede pasar de 100."
					: "El " + name + " no puede pasar de " + MAX_VALUE.toPlainString() + ".");
		}
		return value.setScale(MAX_DECIMALS);
	}

	private static ProblemException invalidDuration() {
		return invalid("La duración va de " + MIN_DURATION + " a " + MAX_DURATION + " minutos, de a " + DURATION_STEP
				+ ".");
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
