package com.aulaquest.economy.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Un asiento del libro de vidas.
 *
 * @param type {@code INITIAL_CREDIT}, {@code PURCHASE_CREDIT}, {@code RECOVERY_CREDIT} o
 *     {@code CHALLENGE_DEBIT}
 * @param quantity con signo
 */
public record LivesMoved(UUID organizationId, UUID cohortId, UUID studentId, UUID entryId, String type, int quantity,
		int livesAfter, Instant occurredAt) {
}
