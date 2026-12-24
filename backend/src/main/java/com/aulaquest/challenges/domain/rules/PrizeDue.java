package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Las monedas que le corresponden a un intento en este momento ({@code docs/specs/challenges-notas/spec.md}, "La
 * cuenta de las monedas"): la usan el cierre y la corrección. Lo que el intento ya tiene pagado no entra acá: eso
 * lo resta {@code economy}.
 */
public final class PrizeDue {

	private PrizeDue() {
	}

	/**
	 * @param passed si queda aprobado; desaprobado o anulado no le corresponde nada
	 * @param rewardCoins el premio fijado al abrirlo
	 * @param unrecoveredByOthers lo no recuperado de los <b>otros</b> intentos del alumno en el desafío
	 * @param passedElsewhere si otro intento normal válido ya lo tiene aprobado
	 * @return el premio menos lo no recuperado, nunca menos de 0 y sin centavos
	 */
	public static int coins(boolean passed, int rewardCoins, BigDecimal unrecoveredByOthers, boolean passedElsewhere) {
		if (!passed || passedElsewhere) {
			return 0;
		}
		return BigDecimal.valueOf(rewardCoins).subtract(unrecoveredByOthers).max(BigDecimal.ZERO)
				.setScale(0, RoundingMode.DOWN).intValueExact();
	}
}
