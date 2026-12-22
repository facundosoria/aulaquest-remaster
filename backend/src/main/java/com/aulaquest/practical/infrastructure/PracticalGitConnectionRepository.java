package com.aulaquest.practical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.GitConnection;
import com.aulaquest.practical.domain.port.GitConnections;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface PracticalGitConnectionRepository extends Repository<GitConnection, UUID>, GitConnections {

	/** Solo para {@link PracticalRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<GitConnection> findForUpdateFirstBy();
}
