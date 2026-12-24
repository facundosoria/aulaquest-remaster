package com.aulaquest.market.domain.port;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.rules.ItemType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

/**
 * Las ofertas de la organización del hilo. Se cambian con la oferta bloqueada ({@link RowLocks}): editar
 * y vender leen el stock después del bloqueo.
 */
public interface Offers {

	/** Guarda ya: la compra necesita el id de la oferta y una oferta nueva lo necesita para responder. */
	Offer saveAndFlush(Offer offer);

	Optional<Offer> findByIdAndCohortId(UUID id, UUID cohortId);

	Page<Offer> findByCohortId(UUID cohortId, Pageable pageable);

	Page<Offer> findByCohortIdAndActive(UUID cohortId, boolean active, Pageable pageable);

	/** La tienda: las activas y sin vencer a esa hora, de los tipos pedidos, también las agotadas. */
	@Query("select o from MarketOffer o where o.cohortId = :cohortId and o.active = true"
			+ " and o.itemType in :types and (o.expiresAt is null or o.expiresAt > :now)")
	Page<Offer> findStore(UUID cohortId, Collection<ItemType> types, Instant now, Pageable pageable);
}
