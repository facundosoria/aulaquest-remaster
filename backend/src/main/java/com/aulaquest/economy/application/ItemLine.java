package com.aulaquest.economy.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.domain.Item;

/** Un ítem del inventario. */
public record ItemLine(UUID id, UUID orderId, String itemType, String effect, String name, Integer uses,
		Integer remainingUses, Integer durationMinutes, BigDecimal multiplier, String challengeScope,
		boolean usableInExams, String consumptionRule, String status, Instant acquiredAt) {

	static ItemLine of(Item item) {
		return new ItemLine(item.id(), item.orderId(), item.itemType().name(), item.effect(), item.name(), item.uses(),
				item.remainingUses(), item.durationMinutes(), item.multiplier(), item.challengeScope().name(),
				item.usableInExams(), item.consumptionRule() == null ? null : item.consumptionRule().name(),
				item.status().name(), item.acquiredAt());
	}
}
