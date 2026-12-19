package com.aulaquest.economy.spi.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Un asiento del libro de monedas.
 *
 * @param type {@code MANUAL_GRANT_CREDIT}, {@code MANUAL_GRANT_DEBIT}, {@code PURCHASE_DEBIT},
 *     {@code REVERSAL} o {@code CHALLENGE_CREDIT}
 * @param amount con signo
 */
public record CoinsMoved(UUID organizationId, UUID cohortId, UUID studentId, UUID entryId, String type,
		BigDecimal amount, BigDecimal balanceAfter, Instant occurredAt) {
}
