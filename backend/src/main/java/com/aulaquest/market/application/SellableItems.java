package com.aulaquest.market.application;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.SellableTypes;
import com.aulaquest.market.domain.rules.UnavailableReason;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.stereotype.Component;

/** Qué se puede vender: el único lugar que lo decide, para publicar, editar, mostrar y comprar. */
@Component
class SellableItems {

	private final SellableTypes sellable;

	SellableItems(Optional<SellableTypes> replacement) {
		this.sellable = replacement.orElse(SellableTypes.WITH_EFFECT);
	}

	Set<ItemType> types() {
		return sellable.get();
	}

	boolean sells(ItemType type) {
		return types().contains(type);
	}

	/** Para publicar o dejar activa una oferta: 409 {@code conflict} si su tipo no se vende. */
	void requireForOffer(ItemType type) {
		if (!sells(type)) {
			throw new ProblemException(ProblemType.CONFLICT,
					"Ese tipo de ítem todavía no tiene efecto: no se puede publicar ni dejar activa una oferta de él.",
					Map.of("reason", UnavailableReason.NO_EFFECT_YET.name()));
		}
	}
}
