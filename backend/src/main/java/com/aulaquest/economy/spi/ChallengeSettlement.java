package com.aulaquest.economy.spi;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * El cierre de un intento.
 *
 * @param coins el premio si lo aprobó: 0 o más, con hasta dos decimales. Desaprobado, tiene que ser 0
 * @param description hasta 100 caracteres; queda en el asiento del premio
 * @param keepLife desaprobado, pero no pierde la vida que puso en juego: el desafío ya estaba aprobado en otro
 *     intento
 */
public record ChallengeSettlement(UUID cohortId, UUID studentId, UUID attemptId, boolean passed, BigDecimal coins,
		String description, boolean keepLife) {

	/** La liquidación común: desaprobado con una vida en juego, la pierde. */
	public ChallengeSettlement(UUID cohortId, UUID studentId, UUID attemptId, boolean passed, BigDecimal coins,
			String description) {
		this(cohortId, studentId, attemptId, passed, coins, description, false);
	}
}
