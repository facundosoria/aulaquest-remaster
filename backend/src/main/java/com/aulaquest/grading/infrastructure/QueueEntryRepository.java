package com.aulaquest.grading.infrastructure;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.EntryStatus;
import com.aulaquest.grading.domain.QueueEntry;
import com.aulaquest.grading.domain.port.QueueEntries;
import com.aulaquest.grading.spi.GradingProfile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface QueueEntryRepository extends Repository<QueueEntry, UUID>, QueueEntries {

	/** Solo para {@link GradingRowLocking}, que relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<QueueEntry> findForUpdateByJobId(UUID jobId);

	/** Solo para {@link GradingRowLocking}, con el candado de la cola ya tomado. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<QueueEntry> findFirstForUpdateByStatusAndProfileInOrderByQueuedAtAscJobIdAsc(EntryStatus status,
			Collection<GradingProfile> profiles);
}
