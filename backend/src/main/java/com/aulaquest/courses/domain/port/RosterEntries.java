package com.aulaquest.courses.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.RosterStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Las filas de las listas de la organización del hilo. */
public interface RosterEntries {

	RosterEntry save(RosterEntry entry);

	/** Todas las de la cohorte: son como mucho {@link RosterEntry#MAX_PER_COHORT}. */
	List<RosterEntry> findByCohortId(UUID cohortId);

	Page<RosterEntry> findByCohortId(UUID cohortId, Pageable pageable);

	Optional<RosterEntry> findByIdAndCohortId(UUID id, UUID cohortId);

	void delete(RosterEntry entry);

	Page<RosterEntry> findByCohortIdAndStatus(UUID cohortId, RosterStatus status, Pageable pageable);
}
