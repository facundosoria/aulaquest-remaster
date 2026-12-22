package com.aulaquest.practical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.GitInstallFlow;
import com.aulaquest.practical.domain.port.GitInstallFlows;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface PracticalGitInstallFlowRepository extends Repository<GitInstallFlow, UUID>, GitInstallFlows {

	/** Solo para {@link PracticalRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<GitInstallFlow> findForUpdateByStateHash(String stateHash);
}
