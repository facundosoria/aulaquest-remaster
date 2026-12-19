package com.aulaquest.theoretical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Composition;
import com.aulaquest.theoretical.domain.port.Compositions;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface CompositionRepository extends Repository<Composition, UUID>, Compositions {

	/** Solo para {@link TheoreticalRowLocking}, que relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Composition> findForUpdateByChallengeId(UUID challengeId);
}
