package com.aulaquest.grading.infrastructure;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.EntryStatus;
import com.aulaquest.grading.domain.GradingJob;
import com.aulaquest.grading.domain.QueueEntry;
import com.aulaquest.grading.domain.QueueLock;
import com.aulaquest.grading.domain.port.RowLocks;
import com.aulaquest.grading.spi.GradingProfile;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio y después relee la fila: si ya estaba cargada en la transacción,
 * Hibernate devuelve esa instancia con lo que tenía antes de esperar el bloqueo, y {@code refresh} la pisa con lo que
 * hay en la base. Como {@code community.CommunityRowLocking}.
 */
@Component
class GradingRowLocking implements RowLocks {

	private final QueueLockRepository queueLock;
	private final QueueEntryRepository entries;
	private final GradingJobRepository jobs;
	private final EntityManager entityManager;

	GradingRowLocking(QueueLockRepository queueLock, QueueEntryRepository entries, GradingJobRepository jobs,
			EntityManager entityManager) {
		this.queueLock = queueLock;
		this.entries = entries;
		this.jobs = jobs;
		this.entityManager = entityManager;
	}

	@Override
	public void lockQueue() {
		queueLock.findForUpdateById(QueueLock.ID)
				.orElseThrow(() -> new IllegalStateException("Falta la fila del candado de la cola (la crea la migración)."));
	}

	@Override
	public Optional<QueueEntry> lockEntry(UUID jobId) {
		return entries.findForUpdateByJobId(jobId).map(this::reread);
	}

	@Override
	public Optional<QueueEntry> lockOldestQueued(Collection<GradingProfile> profiles) {
		return entries.findFirstForUpdateByStatusAndProfileInOrderByQueuedAtAscJobIdAsc(EntryStatus.QUEUED, profiles)
				.map(this::reread);
	}

	@Override
	public Optional<GradingJob> lockJob(UUID jobId) {
		return jobs.findForUpdateById(jobId).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
