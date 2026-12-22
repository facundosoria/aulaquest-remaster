package com.aulaquest.grading.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.GradingJob;
import com.aulaquest.grading.domain.port.Jobs;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface GradingJobRepository extends Repository<GradingJob, UUID>, Jobs {

	/** Solo para {@link GradingRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<GradingJob> findForUpdateById(UUID id);
}
