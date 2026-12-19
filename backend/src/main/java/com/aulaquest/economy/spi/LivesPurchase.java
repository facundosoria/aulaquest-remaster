package com.aulaquest.economy.spi;

import java.util.UUID;

/**
 * Vidas compradas: entran todas o ninguna.
 *
 * @param lives 1 o más
 * @param referenceId la orden: la misma no se acredita dos veces
 */
public record LivesPurchase(UUID cohortId, UUID studentId, int lives, UUID referenceId) {
}
