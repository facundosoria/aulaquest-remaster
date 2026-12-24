package com.aulaquest.market.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.market.application.OfferDetails;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;

/**
 * Una oferta como la ve quien maneja la tienda. Sin límite, {@code totalStock} y {@code availableStock} van vacíos;
 * {@code sellable} en falso es un tipo que hoy no se vende: la oferta no sale en la tienda ni se puede comprar.
 */
public record OfferResponse(UUID id, UUID cohortId, String templateKey, ItemType itemType, String name,
		String description, int price, Integer totalStock, Integer availableStock, int unitsSold, boolean active,
		Instant expiresAt, Integer uses, Integer durationMinutes, BigDecimal multiplier, ChallengeScope challengeScope,
		Boolean usableInExams, ConsumptionRule consumptionRule, Integer livesGranted, Instant createdAt,
		Instant updatedAt, boolean sellable) {

	public static OfferResponse of(OfferDetails offer) {
		Mechanics m = offer.mechanics();
		return new OfferResponse(offer.id(), offer.cohortId(), offer.templateKey(), offer.itemType(), offer.name(),
				offer.description(), offer.price(), offer.totalStock(), offer.availableStock(), offer.unitsSold(),
				offer.active(), offer.expiresAt(), m.uses(), m.durationMinutes(), m.multiplier(), m.challengeScope(),
				m.usableInExams(), m.consumptionRule(), m.livesGranted(), offer.createdAt(), offer.updatedAt(), offer.sellable());
	}
}
