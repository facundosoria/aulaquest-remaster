package com.aulaquest.chat.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.BlockOwner;
import com.aulaquest.chat.domain.port.BlockOwners;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ChatBlockOwnerRepository extends Repository<BlockOwner, UUID>, BlockOwners {

	/** Solo para {@link ChatRowLocking}, que relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<BlockOwner> findForUpdateById(UUID accountId);
}
