package com.aulaquest.market.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;
import com.aulaquest.market.domain.rules.UnavailableReason;

/**
 * Una oferta como la ve el alumno en la tienda.
 *
 * @param unavailableReason por qué no se puede comprar ahora, o {@code null} si se puede
 */
public record StoreOfferDetails(UUID id, ItemType itemType, String name, String description, int price,
		Integer availableStock, Instant expiresAt, Mechanics mechanics, boolean purchasable,
		UnavailableReason unavailableReason) {

	static StoreOfferDetails of(Offer offer, boolean cohortActive, Instant now) {
		UnavailableReason reason = cohortActive ? offer.unavailableReason(now).orElse(null)
				: UnavailableReason.COHORT_NOT_ACTIVE;
		return new StoreOfferDetails(offer.id(), offer.itemType(), offer.name(), offer.description(), offer.price(),
				offer.availableStock(), offer.expiresAt(), offer.mechanics(), reason == null, reason);
	}
}
