package com.aulaquest.practical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.Workspace;
import com.aulaquest.practical.domain.port.Workspaces;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface PracticalWorkspaceRepository extends Repository<Workspace, UUID>, Workspaces {

	/** Solo para {@link PracticalRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Workspace> findForUpdateByAttemptId(UUID attemptId);
}
