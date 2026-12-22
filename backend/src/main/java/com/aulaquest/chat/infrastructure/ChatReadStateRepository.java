package com.aulaquest.chat.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.port.ReadStates;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ChatReadStateRepository extends Repository<ReadState, ReadState.Key>, ReadStates {

	/** Solo para {@link ChatRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<ReadState> findForUpdateByRoomIdAndAccountId(UUID roomId, UUID accountId);
}
