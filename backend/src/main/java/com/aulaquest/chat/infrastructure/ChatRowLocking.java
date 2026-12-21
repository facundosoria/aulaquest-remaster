package com.aulaquest.chat.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.BlockOwner;
import com.aulaquest.chat.domain.Message;
import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.Report;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.Sender;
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
	private final ChatMessageRepository messages;
	private final ChatReportRepository reports;
	private final ChatSenderRepository senders;
	private final EntityManager entityManager;

	ChatRowLocking(ChatRoomRepository rooms, ChatReadStateRepository readStates, ChatBlockOwnerRepository blockOwners,
			ChatMessageRepository messages, ChatReportRepository reports, ChatSenderRepository senders,
			EntityManager entityManager) {
		this.rooms = rooms;
		this.readStates = readStates;
		this.blockOwners = blockOwners;
		this.messages = messages;
		this.reports = reports;
		this.senders = senders;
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
	public Optional<Message> lockMessage(UUID messageId) {
		return messages.findForUpdateById(messageId).map(this::reread);
	}

	@Override
	public Optional<Report> lockReport(UUID reportId) {
		return reports.findForUpdateById(reportId).map(this::reread);
	}

	@Override
	public Optional<BlockOwner> lockBlockOwner(UUID accountId) {
		return blockOwners.findForUpdateById(accountId).map(this::reread);
	}

	@Override
	public Optional<Sender> lockSender(UUID accountId) {
		return senders.findForUpdateById(accountId).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
