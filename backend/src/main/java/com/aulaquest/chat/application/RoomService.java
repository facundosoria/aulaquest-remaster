package com.aulaquest.chat.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Messages;
import com.aulaquest.chat.domain.port.ReadStates;
import com.aulaquest.chat.domain.port.Rooms;
import com.aulaquest.chat.domain.rules.ChatAccessRules;
import com.aulaquest.chat.domain.rules.ChatAccessRules.Access;
import com.aulaquest.chat.domain.rules.ChatAccessRules.Outcome;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Las salas que ve una cuenta: la de una cohorte (se crea la primera vez que alguien la pide), la de una sala por su
 * id y la lista de las suyas. El acceso lo decide {@link ChatAccess}; este servicio solo arma lo que se ve. Lo que se
 * lee por el {@code spi} de otros módulos se pregunta en cada pedido: la lista de "mis salas" es la unión de las
 * cohortes que la cuenta cursa y las que da, en una consulta por cada una de las dos listas y, por cohorte, el
 * estado y el papel.
 */
@Service
public class RoomService {

	private final Rooms rooms;
	private final Messages messages;
	private final ReadStates readStates;
	private final ChatAccess access;
	private final ChatNames names;
	private final RoomProvisioner provisioner;
	private final CohortDirectory directory;
	private final CohortMemberships memberships;
	private final TransactionTemplate readOnly;

	public RoomService(Rooms rooms, Messages messages, ReadStates readStates, ChatAccess access, ChatNames names,
			RoomProvisioner provisioner, CohortDirectory directory, CohortMemberships memberships,
			PlatformTransactionManager transactions) {
		this.rooms = rooms;
		this.messages = messages;
		this.readStates = readStates;
		this.access = access;
		this.names = names;
		this.provisioner = provisioner;
		this.directory = directory;
		this.memberships = memberships;
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
	}

	/** La sala de la cohorte, creada la primera vez que se pide. 404 o 403 si no es de quien pide. */
	public RoomDetails cohortRoom(AuthenticatedUser user, UUID cohortId) {
		// Sin transacción: crear la sala confirma en la suya, y recién después se lee con ella.
		access.cohortAccess(cohortId, user);
		Room room = provisioner.ensureCohortRoom(cohortId);
		return readOnly.execute(status -> {
			ChatAccess.Resolved resolved = access.resolve(room.id(), user);
			return details(List.of(resolved), user, null).get(0);
		});
	}

	/** Una sala por su id. */
	public RoomDetails room(AuthenticatedUser user, UUID roomId) {
		return readOnly.execute(status -> details(List.of(access.resolve(roomId, user)), user, null).get(0));
	}

	/**
	 * Las salas de la cuenta, la que tuvo el último mensaje primero: las de las cohortes que cursa o en las que tiene un
	 * papel (las que todavía no existen se crean ahora, una vez por cohorte) y sus directos. Una cohorte en borrador solo
	 * la ve su personal. Lo que puede hacer en cada sala (y por eso cuánto cuesta saberlo) se calcula solo para las de
	 * la página que se devuelve: para ordenar basta con la hora del último mensaje y el nombre.
	 */
	public PageResponse<RoomDetails> list(AuthenticatedUser user, int page, int size) {
		Pages.request(page, size, Sort.unsorted());
		Set<UUID> staffIn = memberships.cohortsWhereStaff(user.accountId());
		Set<UUID> studentIn = memberships.cohortsWhereStudent(user.accountId());
		Set<UUID> cohortIds = new HashSet<>(staffIn);
		cohortIds.addAll(studentIn);
		Map<UUID, CohortSummary> cohorts = cohortsById(cohortIds);
		// Crear las que faltan fuera de la transacción de lectura: cada una confirma en la suya.
		cohorts.keySet().forEach(provisioner::ensureCohortRoom);
		return readOnly.execute(status -> {
			List<Listed> all = new ArrayList<>();
			for (Room room : rooms.findByCohortIdIn(cohorts.keySet())) {
				CohortSummary cohort = cohorts.get(room.cohortId());
				StaffRole role = staffIn.contains(cohort.id()) ? memberships.staffRole(cohort.id(), user.accountId())
						.orElse(null) : null;
				Access decided = ChatAccessRules.cohortRoom(cohort.status(), role, studentIn.contains(cohort.id()), false);
				if (decided.outcome() == Outcome.OK) {
					all.add(new Listed(room, cohort.name(), new ChatAccess.Resolved(room, cohort, decided, role)));
				}
			}
			List<Room> directs = rooms.findDirectsOf(user.accountId());
			ChatNames.Lookup peers = names.of(directs.stream().map(r -> r.pair().otherThan(user.accountId())).toList());
			for (Room room : directs) {
				all.add(new Listed(room, fullName(peers.person(room.pair().otherThan(user.accountId()))), null));
			}
			List<Listed> ordered = all.stream().sorted(Comparator
					.comparing((Listed l) -> l.room().lastMessageAt(), Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
					.thenComparing(Listed::title, Comparator.nullsLast(Comparator.<String>naturalOrder()))
					.thenComparing(l -> l.room().id())).toList();
			int from = (int) Math.min((long) page * size, ordered.size());
			int to = Math.min(from + size, ordered.size());
			ChatAccess.Sharing sharing = access.sharing(user.accountId(), cohorts);
			List<ChatAccess.Resolved> visible = new ArrayList<>();
			for (Listed listed : ordered.subList(from, to)) {
				visible.add(listed.resolved() != null ? listed.resolved() : access.resolveDirect(listed.room(), user, sharing));
			}
			return new PageResponse<>(details(visible, user, peers), page, size, ordered.size());
		});
	}

	/** Una sala de la lista: con lo que hace falta para ordenarla y, si es de cohorte, ya con su acceso. */
	private record Listed(Room room, String title, ChatAccess.Resolved resolved) {
	}

	/**
	 * Arma el detalle de cada sala para quien pide: lo que puede hacer, la marca de lectura y lo que le falta leer,
	 * con dos consultas para todas las salas (marcas y no leídos). Los nombres de los directos salen de {@code known}
	 * si ya se buscaron, o de una consulta.
	 */
	List<RoomDetails> details(List<ChatAccess.Resolved> resolved, AuthenticatedUser user, ChatNames.Lookup known) {
		List<UUID> roomIds = resolved.stream().map(r -> r.room().id()).toList();
		Map<UUID, Long> readUpTo = new HashMap<>();
		Map<UUID, Long> unread = new HashMap<>();
		if (!roomIds.isEmpty()) {
			for (ReadState state : readStates.findByAccountIdAndRoomIdIn(user.accountId(), roomIds)) {
				readUpTo.put(state.roomId(), state.lastReadSeq());
			}
			for (Messages.RoomUnread row : messages.unreadByRoom(roomIds, user.accountId())) {
				unread.put(row.roomId(), row.unread());
			}
		}
		ChatNames.Lookup people = known != null ? known : names.of(resolved.stream().filter(r -> r.room().isDirect())
				.map(r -> r.room().pair().otherThan(user.accountId())).toList());
		List<RoomDetails> details = new ArrayList<>();
		for (ChatAccess.Resolved r : resolved) {
			Room room = r.room();
			Access decided = r.access();
			// Quien lee para moderar sin ser miembro no tiene nada pendiente que leer.
			long pending = decided.isMember() ? unread.getOrDefault(room.id(), 0L) : 0;
			RoomDetails.Person peer = room.isDirect() ? people.person(room.pair().otherThan(user.accountId())) : null;
			String title = room.isDirect() ? fullName(peer) : r.cohort().name();
			details.add(new RoomDetails(room.id(), room.kind(), room.cohortId(), title, peer, decided.canWrite(),
					decided.readOnlyReason(), decided.canModerate(), room.lastSeq(), readUpTo.getOrDefault(room.id(), 0L),
					pending, room.lastMessageAt()));
		}
		return details;
	}

	/** El nombre de una cuenta para titular el directo; nulo si la cuenta ya no existe. */
	private static String fullName(RoomDetails.Person person) {
		if (person.firstNames() == null && person.lastNames() == null) {
			return null;
		}
		return ((person.firstNames() == null ? "" : person.firstNames()) + " "
				+ (person.lastNames() == null ? "" : person.lastNames())).trim();
	}

	private Map<UUID, CohortSummary> cohortsById(Set<UUID> cohortIds) {
		Map<UUID, CohortSummary> byId = new HashMap<>();
		// Las activas vienen juntas; solo las demás (borrador, archivadas) se piden una por una.
		directory.active().stream().filter(c -> cohortIds.contains(c.id())).forEach(c -> byId.put(c.id(), c));
		for (UUID id : cohortIds) {
			if (!byId.containsKey(id)) {
				directory.find(id).ifPresent(c -> byId.put(id, c));
			}
		}
		return byId;
	}
}
