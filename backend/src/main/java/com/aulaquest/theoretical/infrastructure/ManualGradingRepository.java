package com.aulaquest.theoretical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.ManualGrading;
import com.aulaquest.theoretical.domain.port.ManualGradings;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ManualGradingRepository extends Repository<ManualGrading, UUID>, ManualGradings {

	/** Solo para {@link TheoreticalRowLocking}, que relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<ManualGrading> findForUpdateByAttemptId(UUID attemptId);
}
