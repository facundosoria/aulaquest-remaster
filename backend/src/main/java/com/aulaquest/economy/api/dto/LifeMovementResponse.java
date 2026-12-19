package com.aulaquest.economy.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.application.LifeMovement;

public record LifeMovementResponse(UUID id, String type, int quantity, int livesAfter, Instant createdAt) {

	public static LifeMovementResponse of(LifeMovement movement) {
		return new LifeMovementResponse(movement.id(), movement.type(), movement.quantity(), movement.livesAfter(),
				movement.createdAt());
	}
}
