package com.aulaquest.grading.infrastructure;

import java.util.Optional;

import com.aulaquest.grading.domain.QueueLock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface QueueLockRepository extends Repository<QueueLock, Short> {

	/** Solo para {@link GradingRowLocking}. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<QueueLock> findForUpdateById(Short id);
}
