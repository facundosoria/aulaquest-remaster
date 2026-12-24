package com.aulaquest.market.domain.rules;

import java.util.Set;

/**
 * La lista de los tipos que se pueden vender. La de producción es {@link #WITH_EFFECT} y vale mientras nadie dé
 * otra: solo los tests registran un bean que la cambia.
 */
public interface SellableTypes {

	/** Los que hoy hacen algo al comprarse. Un escudo o un multiplicador todavía no se consumen en ningún lado. */
	SellableTypes WITH_EFFECT = () -> Set.of(ItemType.LIFE);

	Set<ItemType> get();
}
