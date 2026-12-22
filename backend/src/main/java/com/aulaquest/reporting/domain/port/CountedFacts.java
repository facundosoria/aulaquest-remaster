package com.aulaquest.reporting.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.reporting.domain.CountedFact;

/** Los hechos ya contados, de la organización del hilo. */
public interface CountedFacts {

	CountedFact saveAndFlush(CountedFact fact);

	Optional<CountedFact> findByKindAndReferenceId(CountedFact.Kind kind, UUID referenceId);
}
