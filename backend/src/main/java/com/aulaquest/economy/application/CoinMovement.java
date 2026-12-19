package com.aulaquest.economy.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.domain.CoinEntry;

/**
 * Un asiento del libro de monedas.
 *
 * @param reversalOf el asiento que anula, si es una anulación
 * @param voided si otro asiento lo anuló
 */
public record CoinMovement(UUID id, String type, BigDecimal amount, BigDecimal balanceAfter, String description,
		UUID reversalOf, boolean voided, Instant createdAt) {

	static CoinMovement of(CoinEntry entry, boolean voided) {
		return new CoinMovement(entry.id(), entry.type().name(), entry.amount(), entry.balanceAfter(),
				entry.description(), entry.reversalOf(), voided, entry.createdAt());
	}
}
