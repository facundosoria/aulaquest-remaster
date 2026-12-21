package com.aulaquest.chat.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Rooms;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ChatRoomRepository extends Repository<Room, UUID>, Rooms {

	@Override
	@Query("""
			SELECT r FROM ChatRoom r
			WHERE r.kind = com.aulaquest.chat.domain.RoomKind.DIRECT AND (r.accountLow = :accountId OR r.accountHigh = :accountId)""")
	List<Room> findDirectsOf(@Param("accountId") UUID accountId);

	/** Solo para {@link ChatRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Room> findForUpdateById(UUID id);
}
