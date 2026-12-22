package com.aulaquest.practical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.Submission;
import com.aulaquest.practical.domain.port.Submissions;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface PracticalSubmissionRepository extends Repository<Submission, UUID>, Submissions {

	/** Solo para {@link PracticalRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Submission> findForUpdateById(UUID id);

	/** Ídem, por la clave del trabajo actual. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Submission> findForUpdateByRequestKey(String requestKey);
}
