package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Lo obtenido y la nota, como el viejo: por pregunta, puntos × fracción con {@code HALF_UP} a dos decimales
 * ({@code th/services/GradingService.java:183}); la nota, lo obtenido sobre lo posible por 100, entre 0 y 100
 * con dos decimales ({@code th/services/GradeConsolidator.java:67-71}). Con 3 × 33,33 todo bien da 100,00.
 */
public final class Grade {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final int SCALE = 2;

	private Grade() {
	}

	public static BigDecimal earned(BigDecimal points, BigDecimal fraction) {
		return points.multiply(fraction).setScale(SCALE, RoundingMode.HALF_UP);
	}

	/** @param earned lo obtenido en cada pregunta (con penalidades); @param possible lo que valía cada una */
	public static BigDecimal of(List<BigDecimal> earned, List<BigDecimal> possible) {
		BigDecimal obtained = earned.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal total = possible.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal grade = total.signum() > 0 ? obtained.multiply(HUNDRED).divide(total, SCALE, RoundingMode.HALF_UP)
				: obtained;
		return grade.max(BigDecimal.ZERO).min(HUNDRED).setScale(SCALE, RoundingMode.HALF_UP);
	}
}
