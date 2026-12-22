package com.aulaquest.grading.domain.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.EntryStatus;
import com.aulaquest.grading.domain.QueueEntry;
import com.aulaquest.grading.spi.GradingProfile;

/**
 * Las entradas de la cola de toda la instalación (sin filtro de organización). Lo que se lee acá sin bloqueo sirve
 * para saber a qué organización ir o qué mirar; decidir se decide con {@link RowLocks}.
 */
public interface QueueEntries {

	QueueEntry saveAndFlush(QueueEntry entry);

	Optional<QueueEntry> findById(UUID jobId);

	/** El cupo de la instalación: los que esperan worker ({@code QUEUED}). */
	long countByStatus(EntryStatus status);

	/** El cupo del alumno: sus trabajos sin terminar en esa organización. */
	long countByOrganizationIdAndStudentIdAndStatusIn(UUID organizationId, UUID studentId,
			Collection<EntryStatus> statuses);

	/** El más viejo en cola de esos perfiles, sin bloquear: para saber de qué organización es. */
	Optional<QueueEntry> findFirstByStatusAndProfileInOrderByQueuedAtAscJobIdAsc(EntryStatus status,
			Collection<GradingProfile> profiles);

	/** Los tomados con el lease vencido a esa hora, los que vencieron antes primero; hasta 100 por pasada. */
	List<QueueEntry> findTop100ByStatusAndLeaseExpiresAtLessThanEqualOrderByLeaseExpiresAtAscJobIdAsc(
			EntryStatus status, Instant now);
}
