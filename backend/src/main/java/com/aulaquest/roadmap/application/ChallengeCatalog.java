package com.aulaquest.roadmap.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeSummary;
import org.springframework.stereotype.Component;

/** Lo que {@code challenges} dice de los desafíos de un camino, leído en el momento: {@code roadmap} no lo copia. */
@Component
class ChallengeCatalog {

	private final ChallengeDirectory directory;

	ChallengeCatalog(ChallengeDirectory directory) {
		this.directory = directory;
	}

	/** Los desafíos pedidos que existen, por id. */
	Map<UUID, ChallengeSummary> of(UUID cohortId, Collection<UUID> challengeIds) {
		Map<UUID, ChallengeSummary> found = new HashMap<>();
		for (UUID id : challengeIds) {
			directory.find(id).filter(summary -> summary.cohortId().equals(cohortId))
					.ifPresent(summary -> found.put(id, summary));
		}
		return found;
	}
}
