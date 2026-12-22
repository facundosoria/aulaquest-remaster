package com.aulaquest.practical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.port.Contents;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface PracticalContentRepository extends Repository<PracticalContent, UUID>, Contents {

	/** Solo para {@link PracticalRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<PracticalContent> findForUpdateByChallengeId(UUID challengeId);
}
