package com.aulaquest.economy.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.application.ItemLine;

public record ItemResponse(UUID id, UUID orderId, String itemType, String effect, String name, Integer uses,
		Integer remainingUses, Integer durationMinutes, BigDecimal multiplier, String challengeScope,
		boolean usableInExams, String consumptionRule, String status, Instant acquiredAt) {

	public static ItemResponse of(ItemLine item) {
		return new ItemResponse(item.id(), item.orderId(), item.itemType(), item.effect(), item.name(), item.uses(),
				item.remainingUses(), item.durationMinutes(), item.multiplier(), item.challengeScope(),
				item.usableInExams(), item.consumptionRule(), item.status(), item.acquiredAt());
	}
}
