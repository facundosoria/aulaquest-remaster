package com.aulaquest.challenges.spi;

import java.util.Optional;
import java.util.UUID;

/** Los desafíos de la organización del hilo, para otro módulo. */
public interface ChallengeDirectory {

	/** El desafío, si es de la organización del hilo, en cualquier estado. */
	Optional<ChallengeSummary> find(UUID challengeId);
}
