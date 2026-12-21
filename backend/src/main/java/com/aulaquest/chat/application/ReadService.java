package com.aulaquest.chat.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Messages;
import com.aulaquest.chat.domain.port.ReadStates;
import com.aulaquest.chat.domain.port.Rooms;
import com.aulaquest.chat.domain.port.RowLocks;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo leído: la marca de hasta qué mensaje leyó cada cuenta en una sala, y cuántos le faltan. La marca no retrocede.
 *
 * <p><b>Fila que bloquea:</b> {@code chat_read_state} de la cuenta y la sala ({@code FOR UPDATE}, releída), y la hora
 * se toma después. La primera marca no tiene fila que bloquear: se crea en una transacción propia ({@code REQUIRES_NEW})
 * y, si otra la creó a la vez, pierde contra la clave y se usa la del otro.
 */
@Service
public class ReadService {

	/** No leídos de la cuenta, en total y por sala (solo las que tienen). */
	public record Unread(long total, List<RoomUnread> rooms) {
	}

	public record RoomUnread(UUID roomId, long unread) {
	}

	private final ReadStates readStates;
	private final Messages messages;
	private final Rooms rooms;
	private final RowLocks locks;
	private final ChatAccess access;
	private final CohortMemberships memberships;
	private final Clock clock;
	private final TransactionTemplate transaction;
	private final TransactionTemplate ownTransaction;
	private final TransactionTemplate readOnly;

	public ReadService(ReadStates readStates, Messages messages, Rooms rooms, RowLocks locks, ChatAccess access,
			CohortMemberships memberships, Clock clock, PlatformTransactionManager transactions) {
		this.readStates = readStates;
		this.messages = messages;
		this.rooms = rooms;
		this.locks = locks;
		this.access = access;
		this.memberships = memberships;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactions);
		this.ownTransaction = new TransactionTemplate(transactions);
		this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
	}

	/**
	 * Marca hasta el mensaje {@code seq} como leído. Un número menor al ya marcado no cambia nada. Más allá del último
	 * mensaje de la sala o negativo es 400. Devuelve lo que le falta leer en la sala.
	 */
	public long markRead(AuthenticatedUser user, UUID roomId, Long seq) {
		if (seq == null || seq < 0) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta el número del último mensaje leído.");
		}
		ChatAccess.Resolved resolved = readOnly.execute(status -> {
			ChatAccess.Resolved found = access.resolve(roomId, user);
			if (!found.access().isMember()) {
				throw ChatAccess.forbidden();
			}
			return found;
		});
		if (seq > resolved.room().lastSeq()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "La sala no tiene un mensaje " + seq + ".");
		}
		ensureState(roomId, user.accountId());
		return transaction.execute(status -> {
			ReadState state = locks.lockReadState(roomId, user.accountId()).orElseThrow();
			// La hora, después del bloqueo de la marca.
			state.advanceTo(seq, clock.instant());
			return messages.unreadByRoom(List.of(roomId), user.accountId()).stream().findFirst()
					.map(Messages.RoomUnread::unread).orElse(0L);
		});
	}

	/** Lo que le falta leer en cada una de sus salas: las de sus cohortes que ya existen y sus directos. */
	public Unread unread(AuthenticatedUser user) {
		Set<UUID> cohortIds = new HashSet<>(memberships.cohortsWhereStaff(user.accountId()));
		cohortIds.addAll(memberships.cohortsWhereStudent(user.accountId()));
		return readOnly.execute(status -> {
			List<UUID> roomIds = new ArrayList<>(rooms.findByCohortIdIn(cohortIds).stream().map(Room::id).toList());
			rooms.findDirectsOf(user.accountId()).forEach(direct -> roomIds.add(direct.id()));
			List<RoomUnread> perRoom = roomIds.isEmpty() ? List.of() : messages.unreadByRoom(roomIds, user.accountId())
					.stream().map(row -> new RoomUnread(row.roomId(), row.unread())).toList();
			return new Unread(perRoom.stream().mapToLong(RoomUnread::unread).sum(), perRoom);
		});
	}

	private void ensureState(UUID roomId, UUID accountId) {
		if (readStates.findByRoomIdAndAccountId(roomId, accountId).isPresent()) {
			return;
		}
		try {
			ownTransaction.executeWithoutResult(status ->
					readStates.saveAndFlush(new ReadState(roomId, accountId, 0, clock.instant())));
		}
		catch (DataIntegrityViolationException createdByAnother) {
			// La creó otra a la vez: existe, y se bloquea abajo.
		}
	}
}
