package com.aulaquest.market.domain.rules;

import java.util.Optional;

import com.aulaquest.economy.spi.ItemKind;

/**
 * Qué vende una oferta: los cuatro tipos del núcleo del viejo
 * ({@code services/market/src/main/resources/db/migration/V1__baseline.sql:156-182}). Los tres primeros
 * son un ítem del inventario de {@code economy}; la vida no es un ítem: suma vidas a la cuenta.
 */
public enum ItemType {
	SHIELD(ItemKind.SHIELD),
	BOOST_XP(ItemKind.BOOST_XP),
	BOOST_COINS(ItemKind.BOOST_COINS),
	LIFE(null);

	private final ItemKind itemKind;

	ItemType(ItemKind itemKind) {
		this.itemKind = itemKind;
	}

	/** El tipo de ítem que entrega {@code economy}; vacío para la vida. */
	public Optional<ItemKind> itemKind() {
		return Optional.ofNullable(itemKind);
	}

	public boolean isBoost() {
		return this == BOOST_XP || this == BOOST_COINS;
	}
}
