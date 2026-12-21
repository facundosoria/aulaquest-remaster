package com.aulaquest.market.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.market.domain.Offer;
import com.aulaquest.market.domain.port.Offers;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface OfferRepository extends Repository<Offer, UUID>, Offers {

	/** Solo para {@link MarketRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Offer> findForUpdateById(UUID id);
}
