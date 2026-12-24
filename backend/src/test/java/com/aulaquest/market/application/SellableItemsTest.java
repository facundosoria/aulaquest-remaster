package com.aulaquest.market.application;

import java.util.Optional;

import com.aulaquest.market.domain.rules.ItemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 16: sin que nadie dé otra lista, la que vale es la de producción. */
class SellableItemsTest {

	@Test
	void sin_otra_lista_solo_se_vende_la_vida() {
		SellableItems sellable = new SellableItems(Optional.empty());

		assertThat(sellable.types()).containsExactly(ItemType.LIFE);
		for (ItemType type : ItemType.values()) {
			assertThat(sellable.sells(type)).as(type.name()).isEqualTo(type == ItemType.LIFE);
		}
	}
}
