package com.aulaquest.challenges.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.spi.ChallengeStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Los desafíos de la organización del hilo. */
public interface Challenges {

	Challenge save(Challenge challenge);

	Optional<Challenge> findById(UUID id);

	Page<Challenge> findByCohortId(UUID cohortId, Pageable pageable);

	Page<Challenge> findByCohortIdAndStatus(UUID cohortId, ChallengeStatus status, Pageable pageable);

	/** Todos los de la cohorte, el más viejo primero. Para {@code ChallengeDirectory.inCohort}. */
	List<Challenge> findByCohortIdOrderByCreatedAtAscIdAsc(UUID cohortId);
}
