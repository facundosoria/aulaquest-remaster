package com.aulaquest.economy.spi.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Un asiento del libro de monedas.
 *
 * @param type {@code MANUAL_GRANT_CREDIT}, {@code MANUAL_GRANT_DEBIT}, {@code PURCHASE_DEBIT},
 *     {@code REVERSAL}, {@code CHALLENGE_CREDIT}, {@code CHALLENGE_ADJUST_CREDIT} o
 *     {@code CHALLENGE_ADJUST_DEBIT}
 * @param amount con signo
 * @param actorId quien hizo el movimiento (el docente o el administrador de un ajuste o una anulación);
 *     {@code null} cuando lo hizo el sistema (una compra, un premio). {@code notifications} lo usa para no
 *     avisarle a quien se da monedas a sí mismo
 */
public record CoinsMoved(UUID organizationId, UUID cohortId, UUID studentId, UUID entryId, String type,
		BigDecimal amount, BigDecimal balanceAfter, UUID actorId, Instant occurredAt) {
}
