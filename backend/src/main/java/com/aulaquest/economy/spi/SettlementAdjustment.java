package com.aulaquest.economy.spi;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Acomodar lo que pagó un intento ya liquidado, porque su nota cambió de aprobado a desaprobado o al revés.
 *
 * @param revisionId lo pone quien llama: la misma revisión con los mismos datos no mueve nada de nuevo
 * @param passed si el intento queda aprobado
 * @param targetCoins lo que le corresponde tener pagado: 0 o más, con hasta dos decimales. Desaprobado, 0
 * @param description hasta 100 caracteres; queda en el asiento. No cuenta para decir si es el mismo pedido
 */
public record SettlementAdjustment(UUID revisionId, UUID attemptId, UUID cohortId, UUID studentId, boolean passed,
		BigDecimal targetCoins, LifeOutcome lifeOutcome, String description) {
}
