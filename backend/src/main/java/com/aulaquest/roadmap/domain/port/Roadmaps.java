package com.aulaquest.roadmap.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.roadmap.domain.Roadmap;

/** Los caminos de la organización del hilo. Para escribir, el camino se toma con {@link RowLocks#lockRoadmapOf}. */
public interface Roadmaps {

	/** Guarda ya: un camino nuevo choca acá contra el único de su cohorte, y no al confirmar. */
	Roadmap saveAndFlush(Roadmap roadmap);

	Optional<Roadmap> findByCohortId(UUID cohortId);

	Optional<Roadmap> findById(UUID id);
}
