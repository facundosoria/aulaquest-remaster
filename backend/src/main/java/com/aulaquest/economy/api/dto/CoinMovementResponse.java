package com.aulaquest.economy.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.application.CoinMovement;

public record CoinMovementResponse(UUID id, String type, BigDecimal amount, BigDecimal balanceAfter, String description,
		UUID reversalOf, boolean voided, Instant createdAt) {

	public static CoinMovementResponse of(CoinMovement movement) {
		return new CoinMovementResponse(movement.id(), movement.type(), movement.amount(), movement.balanceAfter(),
				movement.description(), movement.reversalOf(), movement.voided(), movement.createdAt());
	}
}
