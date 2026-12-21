package com.aulaquest.market.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.market.domain.Order;
import com.aulaquest.market.domain.rules.ItemType;

/** Lo que ve el alumno de una compra suya. {@code itemId} va vacío en una compra de vidas. */
public record OrderDetails(UUID id, UUID cohortId, UUID offerId, String offerName, ItemType itemType, int quantity,
		int price, String status, String idempotencyKey, UUID itemId, Instant createdAt) {

	static OrderDetails of(Order order) {
		return new OrderDetails(order.id(), order.cohortId(), order.offerId(), order.offerName(), order.itemType(),
				order.quantity(), order.price(), order.status(), order.idempotencyKey(), order.itemId(), order.createdAt());
	}
}
