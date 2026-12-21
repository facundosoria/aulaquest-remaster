package com.aulaquest.chat.application;

import java.util.List;
import java.util.UUID;

import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Blocks;
import com.aulaquest.chat.domain.port.Rooms;
import com.aulaquest.chat.domain.rules.PairKey;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Abrir un mensaje directo con otra cuenta de la organización. Quién es cada una sale de la sesión y de
 * {@code courses.spi}, nunca del cuerpo del pedido.
 *
 * <p>Se abre con quien se comparte una cohorte activa (cada una, alumno validado o con un papel en ella) y sin
 * bloqueo en ningún sentido; si no, 403. Abrirlo otra vez devuelve el mismo (200), también si después se perdió la
 * cohorte en común o hubo un bloqueo: el directo se lee, no se vuelve a crear. Con uno mismo, 400; con una cuenta que
 * no es de la organización, 404.
 *
 * <p><b>Fila que bloquea:</b> ninguna. Crear el directo no lee ni escribe un dato compartido que cambie: dos pedidos
 * a la vez chocan contra el único del par ({@code REQUIRES_NEW}, ver {@link RoomProvisioner#ensureDirect}) y los dos
 * devuelven la misma sala. Un bloqueo o un retiro que ocurre entre la comprobación y la creación no tiene efecto
 * sobre el directo creado: lo que cuenta es lo que diga cada mensaje al escribir, con la sala bloqueada.
 */
@Service
public class DirectService {

	/** El directo y si lo creó este pedido. */
	public record Opened(RoomDetails room, boolean created) {
	}

	private final Rooms rooms;
	private final Blocks blocks;
	private final ChatAccess access;
	private final RoomService roomService;
	private final RoomProvisioner provisioner;
	private final AccountDirectory accounts;
	private final TransactionTemplate readOnly;

	public DirectService(Rooms rooms, Blocks blocks, ChatAccess access, RoomService roomService,
			RoomProvisioner provisioner, AccountDirectory accounts, PlatformTransactionManager transactions) {
		this.rooms = rooms;
		this.blocks = blocks;
		this.access = access;
		this.roomService = roomService;
		this.provisioner = provisioner;
		this.accounts = accounts;
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
	}

	public Opened open(AuthenticatedUser user, UUID peerId) {
		PairKey pair = PairKey.of(user.accountId(), peerId);
		// Sin escribir nada: lo que se pregunta a courses e identity y la sala si ya estaba.
		Room existing = readOnly.execute(status -> {
			if (accounts.find(peerId).isEmpty()) {
				throw new ProblemException(ProblemType.NOT_FOUND, "No existe esa cuenta.");
			}
			Room found = rooms.findByAccountLowAndAccountHigh(pair.low(), pair.high()).orElse(null);
			if (found == null) {
				mustBeAbleToOpen(user.accountId(), peerId);
			}
			return found;
		});
		RoomProvisioner.Ensured ensured = existing != null ? new RoomProvisioner.Ensured(existing, false)
				: provisioner.ensureDirect(pair);
		RoomDetails details = roomService.room(user, ensured.room().id());
		return new Opened(details, ensured.created());
	}

	private void mustBeAbleToOpen(UUID me, UUID peerId) {
		List<UUID> shared = access.sharedActiveCohorts(me, peerId);
		if (shared.isEmpty()) {
			throw new ProblemException(ProblemType.FORBIDDEN, "No comparten una cohorte activa.");
		}
		if (blocks.existsBetween(me, peerId)) {
			throw new ProblemException(ProblemType.FORBIDDEN, "Hay un bloqueo entre las dos cuentas.");
		}
	}
}
