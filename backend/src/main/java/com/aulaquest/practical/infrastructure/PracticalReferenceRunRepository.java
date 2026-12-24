package com.aulaquest.practical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface PracticalReferenceRunRepository extends Repository<ReferenceRun, UUID>, ReferenceRuns {

	/** Solo para {@link PracticalRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<ReferenceRun> findForUpdateById(UUID id);
}
