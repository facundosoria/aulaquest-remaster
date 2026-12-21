package com.aulaquest.chat.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Sender;
import com.aulaquest.chat.domain.port.Senders;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ChatSenderRepository extends Repository<Sender, UUID>, Senders {

	/** Solo para {@link ChatRowLocking}, que relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Sender> findForUpdateById(UUID accountId);
}
