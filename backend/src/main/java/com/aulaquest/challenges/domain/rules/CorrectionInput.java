package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/** Lo que entra al corregir, con sus topes ({@code challenges-notas/spec.md}, criterio 12). */
public final class CorrectionInput {

	public static final int MAX_REASON = 500;

	private CorrectionInput() {
	}

	/** Obligatorio, recortado, de 1 a 500 caracteres (puntos de código, como los cuenta la columna). */
	public static String reason(String raw) {
		String reason = raw == null ? "" : raw.strip();
		if (reason.isEmpty()) {
			throw invalid("Falta el motivo.");
		}
		if (reason.codePointCount(0, reason.length()) > MAX_REASON) {
			throw invalid("El motivo tiene como mucho " + MAX_REASON + " caracteres.");
		}
		return reason;
	}

	/** De 0 a 100 con hasta dos decimales. */
	public static BigDecimal score(BigDecimal score) {
		if (score == null || score.signum() < 0 || score.compareTo(BigDecimal.valueOf(100)) > 0
				|| score.stripTrailingZeros().scale() > 2) {
			throw invalid("La nota va de 0 a 100 con hasta dos decimales.");
		}
		return score.setScale(2);
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
