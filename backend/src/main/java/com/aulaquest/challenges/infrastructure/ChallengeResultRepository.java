package com.aulaquest.challenges.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.Results;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ChallengeResultRepository extends Repository<Result, UUID>, Results {

	/** Solo para {@link ChallengeRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Result> findForUpdateByChallengeIdAndStudentId(UUID challengeId, UUID studentId);
}
