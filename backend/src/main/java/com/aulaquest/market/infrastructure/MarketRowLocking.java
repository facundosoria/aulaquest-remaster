package com.aulaquest.market.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio (que filtra por organización) y después relee la fila: si ya
 * estaba cargada en la transacción, Hibernate devuelve esa instancia con lo que tenía antes de esperar
 * el bloqueo, y {@code refresh} la pisa con lo que hay en la base. Como {@code economy.AccountLocking}.
 */
@Component
class MarketRowLocking implements RowLocks {

	private final OfferRepository offers;
	private final EntityManager entityManager;

	MarketRowLocking(OfferRepository offers, EntityManager entityManager) {
		this.offers = offers;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<Offer> lockOffer(UUID offerId) {
		return offers.findForUpdateById(offerId).map(this::reread);
	}

	private Offer reread(Offer locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
