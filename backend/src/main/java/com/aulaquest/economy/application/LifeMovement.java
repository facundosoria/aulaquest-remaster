package com.aulaquest.economy.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.domain.LifeEntry;

/** Un asiento del libro de vidas. */
public record LifeMovement(UUID id, String type, int quantity, int livesAfter, Instant createdAt) {

	static LifeMovement of(LifeEntry entry) {
		return new LifeMovement(entry.id(), entry.type().name(), entry.quantity(), entry.livesAfter(), entry.createdAt());
	}
}
