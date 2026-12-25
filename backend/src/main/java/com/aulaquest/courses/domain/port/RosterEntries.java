package com.aulaquest.courses.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.RosterStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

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

	/** La fila bloqueada: espera a quien la esté mandando o usando, y la lee como la dejó. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<RosterEntry> findForUpdateByIdAndCohortId(UUID id, UUID cohortId);

	/** Toda la lista, bloqueada fila por fila en orden de id. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	List<RosterEntry> findForUpdateByCohortIdOrderById(UUID cohortId);

	/** Las encoladas de un origen (las que pidió la persona, o las del personal), la más vieja primero. */
	@Query("select e from RosterEntry e where e.status = com.aulaquest.courses.domain.RosterStatus.QUEUED"
			+ " and e.selfRequested = :selfRequested order by e.queuedAt, e.id")
	List<RosterEntry> findQueued(boolean selfRequested, Limit limit);

	/** La fila, si sigue encolada y nadie la tiene tomada ({@code -2}: {@code SKIP LOCKED}). */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select e from RosterEntry e where e.id = :id"
			+ " and e.status = com.aulaquest.courses.domain.RosterStatus.QUEUED")
	Optional<RosterEntry> lockQueued(UUID id);

	Page<RosterEntry> findByCohortIdAndStatus(UUID cohortId, RosterStatus status, Pageable pageable);
}
