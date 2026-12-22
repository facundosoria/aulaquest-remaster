package com.aulaquest.challenges.spi;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Los desafíos de la organización del hilo, para otro módulo. */
public interface ChallengeDirectory {

	/** El desafío, si es de la organización del hilo, en cualquier estado. */
	Optional<ChallengeSummary> find(UUID challengeId);

	/** Todos los desafíos de la cohorte, en cualquier estado. */
	List<ChallengeSummary> inCohort(UUID cohortId);
}
