package com.aulaquest.market.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Una compra quedó confirmada: las monedas cobradas y el ítem entregado (o las vidas sumadas). Como el
 * {@code PURCHASE_CONFIRMED} del viejo
 * ({@code services/market/src/main/java/ar/edu/utn/frc/tup/p4/services/impl/PurchaseNoticeServiceImpl.java:55}).
 *
 * @param itemType {@code SHIELD}, {@code BOOST_XP}, {@code BOOST_COINS} o {@code LIFE}
 * @param price las monedas cobradas
 */
public record PurchaseConfirmed(UUID organizationId, UUID cohortId, UUID studentId, UUID orderId, UUID offerId,
		String itemType, int price, Instant occurredAt) {
}
