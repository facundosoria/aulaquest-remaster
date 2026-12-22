package com.aulaquest.roadmap.application;

import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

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

	/** Los desafíos de la cohorte, por id, en una consulta. */
	Map<UUID, ChallengeSummary> of(UUID cohortId) {
		return directory.inCohort(cohortId).stream().collect(Collectors.toMap(ChallengeSummary::id, Function.identity()));
	}
}
