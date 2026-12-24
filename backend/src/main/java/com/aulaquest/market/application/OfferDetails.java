package com.aulaquest.market.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;

/** Lo que ve de una oferta quien maneja la tienda. */
public record OfferDetails(UUID id, UUID cohortId, String templateKey, ItemType itemType, String name,
		String description, int price, Integer totalStock, Integer availableStock, int unitsSold, boolean active,
		Instant expiresAt, Mechanics mechanics, Instant createdAt, Instant updatedAt, boolean sellable) {

	static OfferDetails of(Offer offer, boolean sellable) {
		return new OfferDetails(offer.id(), offer.cohortId(), offer.templateKey(), offer.itemType(), offer.name(),
				offer.description(), offer.price(), offer.totalStock(), offer.availableStock(), offer.unitsSold(),
				offer.active(), offer.expiresAt(), offer.mechanics(), offer.createdAt(), offer.updatedAt(), sellable);
	}
}
