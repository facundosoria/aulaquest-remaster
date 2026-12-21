package com.aulaquest.chat.application;

import java.time.Clock;
import java.util.UUID;

import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Rooms;
import com.aulaquest.chat.domain.rules.PairKey;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El único que crea la sala de una cohorte, la primera vez que alguien la pide. La crea en una transacción propia
 * ({@code REQUIRES_NEW}) que confirma antes de volver: si otro pedido la creó a la vez, este pierde contra el único
 * {@code (organization_id, cohort_id)} de la tabla, se descarta (una inserción fallida deja abortada la transacción de
 * quien llama) y la sala que quedó es la del otro. Dos pedidos a la vez dejan una sola sala.
 */
@Component
class RoomProvisioner {

	private final Rooms rooms;
	private final Clock clock;
	private final TransactionTemplate ownTransaction;

	RoomProvisioner(Rooms rooms, PlatformTransactionManager transactions, Clock clock) {
		this.rooms = rooms;
		this.clock = clock;
		this.ownTransaction = new TransactionTemplate(transactions);
		this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/** La sala de la cohorte, creada si no existía. La cohorte ya pasó por {@link ChatAccess}. */
	Room ensureCohortRoom(UUID cohortId) {
		return rooms.findByCohortId(cohortId).orElseGet(() -> {
			try {
				ownTransaction.executeWithoutResult(status -> rooms.saveAndFlush(Room.forCohort(cohortId, clock.instant())));
			}
			catch (DataIntegrityViolationException createdByAnother) {
				// La creó otro a la vez: existe, y se lee abajo.
			}
			return rooms.findByCohortId(cohortId).orElseThrow(() -> new IllegalStateException(
					"La sala de la cohorte no se pudo crear ni leer"));
		});
	}

	/** El directo y si lo creó este pedido ({@code false}: ya estaba, o lo creó otro a la vez). */
	record Ensured(Room room, boolean created) {
	}

	/**
	 * El directo del par, creado si no existía, con las mismas garantías que la sala de la cohorte: se crea en su
	 * transacción, y quien pierde contra el único {@code (organization_id, account_low, account_high)} usa el del otro
	 * y no cuenta como quien lo creó. Quien llama ya comprobó que pueden tener un directo.
	 */
	Ensured ensureDirect(PairKey pair) {
		Room existing = rooms.findByAccountLowAndAccountHigh(pair.low(), pair.high()).orElse(null);
		if (existing != null) {
			return new Ensured(existing, false);
		}
		boolean created = true;
		try {
			ownTransaction.executeWithoutResult(status -> rooms.saveAndFlush(Room.direct(pair, clock.instant())));
		}
		catch (DataIntegrityViolationException createdByAnother) {
			created = false;
		}
		return new Ensured(rooms.findByAccountLowAndAccountHigh(pair.low(), pair.high()).orElseThrow(
				() -> new IllegalStateException("El directo no se pudo crear ni leer")), created);
	}
}
