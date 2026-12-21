package com.aulaquest.chat.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.BlockOwner;
import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio (que filtra por organización) y después relee la fila: si ya estaba
 * cargada en la transacción, Hibernate devuelve esa instancia con lo que tenía antes de esperar el bloqueo, y
 * {@code refresh} la pisa con lo que hay en la base. Como {@code community.CommunityRowLocking}.
 */
@Component
class ChatRowLocking implements RowLocks {

	private final ChatRoomRepository rooms;
	private final ChatReadStateRepository readStates;
	private final ChatBlockOwnerRepository blockOwners;
	private final EntityManager entityManager;

	ChatRowLocking(ChatRoomRepository rooms, ChatReadStateRepository readStates, ChatBlockOwnerRepository blockOwners,
			EntityManager entityManager) {
		this.rooms = rooms;
		this.readStates = readStates;
		this.blockOwners = blockOwners;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<Room> lockRoom(UUID roomId) {
		return rooms.findForUpdateById(roomId).map(this::reread);
	}

	@Override
	public Optional<ReadState> lockReadState(UUID roomId, UUID accountId) {
		return readStates.findForUpdateByRoomIdAndAccountId(roomId, accountId).map(this::reread);
	}

	@Override
	public Optional<BlockOwner> lockBlockOwner(UUID accountId) {
		return blockOwners.findForUpdateById(accountId).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
