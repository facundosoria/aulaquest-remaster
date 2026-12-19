package com.aulaquest.economy.spi;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * El cierre de un intento.
 *
 * @param coins el premio si lo aprobó: 0 o más, con hasta dos decimales. Desaprobado, tiene que ser 0
 * @param description hasta 100 caracteres; queda en el asiento del premio
 */
public record ChallengeSettlement(UUID cohortId, UUID studentId, UUID attemptId, boolean passed, BigDecimal coins,
		String description) {
}
