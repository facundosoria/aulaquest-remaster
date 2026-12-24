package com.aulaquest.practical.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.ReferenceRun;

/** Las pruebas de la solución de la organización del hilo. */
public interface ReferenceRuns {

	ReferenceRun saveAndFlush(ReferenceRun run);

	Optional<ReferenceRun> findById(UUID id);
}
