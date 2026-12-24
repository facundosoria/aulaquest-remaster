package com.aulaquest.courses.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.RosterStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;

/** Las filas de las listas de la organización del hilo. */
public interface RosterEntries {

	RosterEntry save(RosterEntry entry);

	/** Todas las de la cohorte: son como mucho {@link RosterEntry#MAX_PER_COHORT}. */
	List<RosterEntry> findByCohortId(UUID cohortId);

	Page<RosterEntry> findByCohortId(UUID cohortId, Pageable pageable);

	Optional<RosterEntry> findByIdAndCohortId(UUID id, UUID cohortId);

	/** La fila de ese correo, bloqueada: se toma después de la cohorte. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<RosterEntry> findForUpdateByCohortIdAndEmail(UUID cohortId, String email);

	/** Las filas sin usar de ese correo, de cualquier cohorte. */
	List<RosterEntry> findByEmailAndAccountIdIsNull(String email);

	void delete(RosterEntry entry);

	Page<RosterEntry> findByCohortIdAndStatus(UUID cohortId, RosterStatus status, Pageable pageable);
}
