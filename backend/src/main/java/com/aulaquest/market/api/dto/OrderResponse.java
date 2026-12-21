package com.aulaquest.market.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.market.application.OrderDetails;
import com.aulaquest.market.domain.rules.ItemType;

/** Una compra. {@code status} es siempre {@code CONFIRMED}; {@code itemId} va vacío en una compra de vidas. */
public record OrderResponse(UUID id, UUID cohortId, UUID offerId, String offerName, ItemType itemType, int quantity,
		int price, String status, String idempotencyKey, UUID itemId, Instant createdAt) {

	public static OrderResponse of(OrderDetails order) {
		return new OrderResponse(order.id(), order.cohortId(), order.offerId(), order.offerName(), order.itemType(),
				order.quantity(), order.price(), order.status(), order.idempotencyKey(), order.itemId(), order.createdAt());
	}
}
