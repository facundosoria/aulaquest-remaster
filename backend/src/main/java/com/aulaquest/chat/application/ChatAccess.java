package com.aulaquest.chat.application;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.chat.domain.ChatPermissions;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Blocks;
import com.aulaquest.chat.domain.port.Rooms;
import com.aulaquest.chat.domain.rules.ChatAccessRules;
import com.aulaquest.chat.domain.rules.ChatAccessRules.Access;
import com.aulaquest.chat.domain.rules.ChatAccessRules.Outcome;
import com.aulaquest.chat.domain.rules.ReadOnlyReason;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Component;

/**
 * El único punto que decide el acceso a una sala: le pregunta a {@code courses} en el momento (la cohorte, el papel
 * de quien pide, si cursa) y devuelve lo que {@link ChatAccessRules} decide, o lanza 404 o 403. Ningún otro servicio
 * le pregunta a {@code courses} por su cuenta, y {@code chat} no escucha ningún evento: un aviso de archivo o de
 * retiro que se pierda no deja escribir en una cohorte archivada ni a un alumno dado de baja, porque no hay copia
 * que desincronizar.
 *
 * <p>Para escribir se pasa dos veces, y la primera no deja nada cargado para la segunda: {@link #resolve}, en una
 * transacción de solo lectura y sin bloqueos (para que quien no es de la sala no pueda hacer esperar a nadie), y
 * {@link #resolveForWrite}, ya con la sala bloqueada, que primero toma la cohorte para compartir con
 * {@code CohortMemberships.confirmOpen}, que ordena lo que se escribe contra un retiro o un archivo en curso, y recién
 * después lee el estado, el papel y la inscripción ({@code confirmStudying} para el alumno). Lo que decide sale de lo
 * que {@code courses} dice después de esperar, y la hora de la escritura se toma después.
 *
 * <p>Un directo es de sus dos cuentas y de nadie más (404 para cualquier otra, también el administrador). Se escribe
 * mientras compartan una cohorte activa (cada una, alumno validado o con un papel) y ninguna haya bloqueado a la otra.
 * Para escribir, con la sala bloqueada, toma para compartir una de esas cohortes y después confirma a las dos cuentas
 * ({@link #resolveForWrite}); el bloqueo se lee después de esperar la sala. Los bloqueos se ordenan por la fila de quien
 * bloquea ({@code BlockService}), no por la sala: un bloqueo y un mensaje a la vez son concurrentes y vale cualquiera
 * de los dos órdenes, pero un mensaje que espera la sala decide con el bloqueo confirmado cuando le toca.
 */
@Component
public class ChatAccess {

	private final Rooms rooms;
	private final CohortDirectory directory;
	private final CohortMemberships memberships;
	private final Blocks blocks;

	ChatAccess(Rooms rooms, CohortDirectory directory, CohortMemberships memberships, Blocks blocks) {
		this.rooms = rooms;
		this.directory = directory;
		this.memberships = memberships;
		this.blocks = blocks;
	}

	/** La sala, su cohorte (nula en un directo) y lo que puede hacer quien pide, con el papel (nulo en un directo). */
	public record Resolved(Room room, CohortSummary cohort, Access access, StaffRole role) {
	}

	/** Lo que decidió la regla y el papel con que lo decidió (nulo si es alumno o administrador sin papel). */
	record Standing(Access access, StaffRole role) {
	}

	/** Lo que puede hacer en la sala de esa cohorte, sin la sala (que quizás todavía no existe). 404 o 403 si no. */
	public Access cohortAccess(UUID cohortId, AuthenticatedUser user) {
		return standing(cohortSummary(cohortId), user).access();
	}

	/** Con quién comparte cohortes activas quien pide, para preguntar por varias cuentas; {@code known} son estados ya leídos. */
	Sharing sharing(UUID me, Map<UUID, CohortSummary> known) {
		return new Sharing(me, known);
	}

	/** Las cohortes activas que dos cuentas comparten, ordenadas por id; vacío si ninguna. */
	List<UUID> sharedActiveCohorts(UUID me, UUID peer) {
		return new Sharing(me).activeCohortsWith(peer);
	}

	/** Para leer, pidiendo la sala por su id: 404 si no existe o no es de quien pide, 403 si es de otro. */
	public Resolved resolve(UUID roomId, AuthenticatedUser user) {
		Room room = roomId == null ? null : rooms.findById(roomId).orElse(null);
		if (room == null) {
			throw notFound();
		}
		if (room.isDirect()) {
			return resolveDirect(room, user, new Sharing(user.accountId()));
		}
		CohortSummary cohort = cohortSummary(room.cohortId());
		Standing standing = standing(cohort, user);
		return new Resolved(room, cohort, standing.access(), standing.role());
	}

	/**
	 * Un directo para leerlo: solo lo ven sus dos cuentas (para cualquier otra, también el administrador, es 404). Se
	 * escribe si comparten una cohorte activa y ninguna bloqueó a la otra; si no, se lee con su motivo. {@code sharing}
	 * es de quien pide, y se reutiliza al armar la lista de salas.
	 */
	Resolved resolveDirect(Room room, AuthenticatedUser user, Sharing sharing) {
		UUID me = user.accountId();
		UUID peer = room.pair().otherThan(me);
		if (peer == null) {
			throw notFound();
		}
		boolean shares = !sharing.activeCohortsWith(peer).isEmpty();
		return new Resolved(room, null, decided(ChatAccessRules.direct(true, shares, blocks.existsBetween(me, peer))), null);
	}

	/**
	 * Para escribir, con la sala ya bloqueada y releída: primero toma la cohorte para compartir hasta el final de la
	 * transacción de quien llama ({@code confirmOpen}, que tiene que poder escribir), y recién después lee de
	 * {@code courses} el estado, el papel y la inscripción ({@code confirmStudying}, si es alumno). Así lo que decide es
	 * lo de después de esperar, y lo que lee no puede cambiar hasta que quien llama confirme. Un alumno que ya no cursa
	 * es 403; una cohorte archivada es 409 {@code COHORT_ARCHIVED}; sin lugar en la sala (el administrador que la lee
	 * para moderar), 403.
	 *
	 * <p>Nada de {@code courses} se lee antes de la toma, ni siquiera el papel ({@code staffRole} carga la cohorte):
	 * leerla antes de esperar deja en la transacción una entity con la versión de antes, y la consulta con bloqueo
	 * que viene después, si la cohorte cambió mientras tanto, falla con "conflicting version" (409
	 * {@code concurrent-modification} en vez de escribir o de {@code chat-read-only}).
	 */
	public Access resolveForWrite(Room room, AuthenticatedUser user) {
		if (room.isDirect()) {
			return resolveDirectForWrite(room, user);
		}
		UUID cohortId = room.cohortId();
		boolean open = memberships.confirmOpen(cohortId);
		Standing standing = standing(cohortSummary(cohortId), user);
		Access access = standing.access();
		if (!access.isMember()) {
			throw forbidden();
		}
		if (!access.canWrite()) {
			throw readOnly(access.readOnlyReason());
		}
		boolean confirmed = open && (standing.role() != null || memberships.confirmStudying(cohortId, user.accountId()));
		if (!confirmed) {
			// Lo que courses confirmó y lo que las consultas dicen no coinciden: una cohorte que se movió en el medio.
			throw readOnly(ReadOnlyReason.COHORT_ARCHIVED);
		}
		return access;
	}

	/**
	 * Un directo para escribir, con la sala ya bloqueada: recorre las cohortes que las dos cuentas tienen en común (solo
	 * sus ids, sin leerlas), en orden por id para que dos pedidos las tomen siempre igual, y se queda con la primera
	 * que, ya tomada para compartir, sigue activa y con las dos cuentas adentro. Recién después mira el bloqueo, que se
	 * lee con lo confirmado hasta ahora. Una cuenta que ya no comparte ninguna (la retiraron, la cohorte se archivó)
	 * es 409 {@code NO_SHARED_ACTIVE_COHORT}; un bloqueo, 409 {@code BLOCKED}. Como en la sala, la cohorte no se lee
	 * antes de tomarla.
	 */
	private Access resolveDirectForWrite(Room room, AuthenticatedUser user) {
		UUID me = user.accountId();
		UUID peer = room.pair().otherThan(me);
		if (peer == null) {
			throw notFound();
		}
		boolean shares = false;
		for (UUID cohortId : commonCohorts(me, peer)) {
			if (stillSharedAndActive(cohortId, me, peer)) {
				shares = true;
				break;
			}
		}
		Access access = decided(ChatAccessRules.direct(true, shares, blocks.existsBetween(me, peer)));
		if (!access.canWrite()) {
			throw readOnly(access.readOnlyReason());
		}
		return access;
	}

	/** Las cohortes de las dos cuentas, de cualquier estado, ordenadas por id; solo ids, sin cargar ninguna. */
	private List<UUID> commonCohorts(UUID me, UUID peer) {
		Set<UUID> common = cohortsOf(me);
		common.retainAll(cohortsOf(peer));
		return common.stream().sorted().toList();
	}

	/**
	 * Si la cohorte, tomada para compartir hasta el final ({@code confirmOpen}, primero), sigue activa y las dos
	 * cuentas siguen en ella (cada una con un papel o cursándola).
	 */
	private boolean stillSharedAndActive(UUID cohortId, UUID me, UUID peer) {
		if (!memberships.confirmOpen(cohortId)) {
			return false;
		}
		boolean active = directory.find(cohortId).map(cohort -> cohort.status() == CohortStatus.ACTIVE).orElse(false);
		return active && stillIn(cohortId, me) && stillIn(cohortId, peer);
	}

	/** Con la cohorte ya tomada: si la cuenta tiene un papel en ella o la cursa. */
	private boolean stillIn(UUID cohortId, UUID accountId) {
		return memberships.staffRole(cohortId, accountId).isPresent() || memberships.confirmStudying(cohortId, accountId);
	}

	/**
	 * Las cohortes activas que una cuenta comparte con otra: cada una es alumno validado o tiene un papel en ella. Se
	 * arma una vez por pedido para quien pide (sus cohortes y lo que ya se sabe del estado de cada una) y se pregunta
	 * por cada otra cuenta con dos consultas.
	 */
	final class Sharing {

		private final Set<UUID> mine;
		private final Map<UUID, Boolean> active = new HashMap<>();

		Sharing(UUID me) {
			this.mine = cohortsOf(me);
		}

		/** Sabiendo ya el estado de algunas cohortes (la lista de salas ya las leyó): no se vuelven a pedir. */
		Sharing(UUID me, Map<UUID, CohortSummary> known) {
			this(me);
			known.forEach((id, cohort) -> active.put(id, cohort.status() == CohortStatus.ACTIVE));
		}

		/** Las que comparte con {@code peer}, ordenadas por id; vacío si ninguna. */
		List<UUID> activeCohortsWith(UUID peer) {
			if (mine.isEmpty()) {
				return List.of();
			}
			Set<UUID> common = new HashSet<>(cohortsOf(peer));
			common.retainAll(mine);
			return common.stream().filter(this::isActive).sorted().toList();
		}

		private boolean isActive(UUID cohortId) {
			return active.computeIfAbsent(cohortId,
					id -> directory.find(id).map(cohort -> cohort.status() == CohortStatus.ACTIVE).orElse(false));
		}
	}

	private Set<UUID> cohortsOf(UUID accountId) {
		Set<UUID> cohorts = new HashSet<>(memberships.cohortsWhereStaff(accountId));
		cohorts.addAll(memberships.cohortsWhereStudent(accountId));
		return cohorts;
	}

	private CohortSummary cohortSummary(UUID cohortId) {
		return cohortId == null ? null : directory.find(cohortId).orElse(null);
	}

	/** Lo que decide la regla para una cohorte ya leída; {@code null} es una cohorte que no existe. */
	Standing standing(CohortSummary cohort, AuthenticatedUser user) {
		if (cohort == null) {
			throw notFound();
		}
		StaffRole role = memberships.staffRole(cohort.id(), user.accountId()).orElse(null);
		boolean student = role == null && cohort.status() != CohortStatus.DRAFT
				&& memberships.isValidatedStudent(cohort.id(), user.accountId());
		return new Standing(decided(ChatAccessRules.cohortRoom(cohort.status(), role, student,
				user.has(ChatPermissions.MODERATION_ALL))), role);
	}

	private static Access decided(Access access) {
		if (access.outcome() == Outcome.NOT_FOUND) {
			throw notFound();
		}
		if (access.outcome() == Outcome.FORBIDDEN) {
			throw forbidden();
		}
		return access;
	}

	static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa sala.");
	}

	static ProblemException forbidden() {
		return new ProblemException(ProblemType.FORBIDDEN, "No tiene lugar en esta sala.");
	}

	static ProblemException readOnly(ReadOnlyReason reason) {
		String detail = switch (reason) {
			case COHORT_ARCHIVED -> "La cohorte está archivada: la sala es de solo lectura.";
			case NO_SHARED_ACTIVE_COHORT -> "Ya no comparten una cohorte activa: la conversación es de solo lectura.";
			case BLOCKED -> "Hay un bloqueo entre las dos cuentas: la conversación es de solo lectura.";
		};
		return new ProblemException(ProblemType.CHAT_READ_ONLY, detail, Map.of("reason", reason.name()));
	}
}
