package com.aulaquest.challenges.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.ChallengeVersion;

/** Las versiones congeladas de los desafíos de la organización del hilo. */
public interface ChallengeVersions {

	ChallengeVersion save(ChallengeVersion version);

	Optional<ChallengeVersion> findById(UUID id);

	/** La vigente: la de número más alto. */
	Optional<ChallengeVersion> findFirstByChallengeIdOrderByNumberDesc(UUID challengeId);
}
