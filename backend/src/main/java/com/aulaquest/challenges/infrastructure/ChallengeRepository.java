package com.aulaquest.challenges.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.port.Challenges;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ChallengeRepository extends Repository<Challenge, UUID>, Challenges {

	/** Solo para {@link ChallengeRowLocking}, que relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Challenge> findForUpdateById(UUID id);

	/** Solo para {@link ChallengeRowLocking}: {@code FOR SHARE}. */
	@Lock(LockModeType.PESSIMISTIC_READ)
	Optional<Challenge> findForShareById(UUID id);
}
