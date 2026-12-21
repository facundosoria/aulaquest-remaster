package com.aulaquest.chat.application;

import java.time.Clock;
import java.util.UUID;

import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Rooms;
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
}
