package com.aulaquest.challenges.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.port.Attempts;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ChallengeAttemptRepository extends Repository<Attempt, UUID>, Attempts {

	/** Solo para {@link ChallengeRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Attempt> findForUpdateById(UUID id);
}
