package com.aulaquest.market.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.market.application.StoreOfferDetails;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;
import com.aulaquest.market.domain.rules.UnavailableReason;

/**
 * Una oferta de la tienda, con lo que el alumno necesita para comprarla.
 *
 * @param availableStock vacío si no tiene límite
 * @param unavailableReason {@code COHORT_NOT_ACTIVE}, {@code SOLD_OUT}…; vacío si se puede comprar
 */
public record StoreOfferResponse(UUID id, ItemType itemType, String name, String description, int price,
		Integer availableStock, Instant expiresAt, Integer uses, Integer durationMinutes, BigDecimal multiplier,
		ChallengeScope challengeScope, Boolean usableInExams, ConsumptionRule consumptionRule, Integer livesGranted,
		boolean purchasable, UnavailableReason unavailableReason) {

	public static StoreOfferResponse of(StoreOfferDetails offer) {
		Mechanics m = offer.mechanics();
		return new StoreOfferResponse(offer.id(), offer.itemType(), offer.name(), offer.description(), offer.price(),
				offer.availableStock(), offer.expiresAt(), m.uses(), m.durationMinutes(), m.multiplier(),
				m.challengeScope(), m.usableInExams(), m.consumptionRule(), m.livesGranted(), offer.purchasable(),
				offer.unavailableReason());
	}
}
