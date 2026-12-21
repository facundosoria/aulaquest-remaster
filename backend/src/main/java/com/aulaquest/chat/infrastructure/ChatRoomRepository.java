package com.aulaquest.chat.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Rooms;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ChatRoomRepository extends Repository<Room, UUID>, Rooms {

	/** Solo para {@link ChatRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Room> findForUpdateById(UUID id);
}
