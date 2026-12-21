package com.aulaquest.chat.application;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.chat.domain.ChatPermissions;
import com.aulaquest.chat.domain.Room;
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
 * {@link #resolveForWrite}, ya con la sala bloqueada, que toma la cohorte para compartir con
 * {@code CohortMemberships.confirmStudying} (alumno) o {@code confirmOpen} (personal), que ordenan lo que se escribe
 * contra un retiro o un archivo en curso, y recién después lee el estado y el papel. Lo que decide sale de lo que
 * {@code courses} dice después de esperar, y la hora de la escritura se toma después.
 */
@Component
public class ChatAccess {

	private final Rooms rooms;
	private final CohortDirectory directory;
	private final CohortMemberships memberships;

	ChatAccess(Rooms rooms, CohortDirectory directory, CohortMemberships memberships) {
		this.rooms = rooms;
		this.directory = directory;
		this.memberships = memberships;
	}

	/** La sala de una cohorte, la cohorte y lo que puede hacer quien pide. */
	public record Resolved(Room room, CohortSummary cohort, Access access, StaffRole role) {
	}

	/** Lo que decidió la regla y el papel con que lo decidió (nulo si es alumno o administrador sin papel). */
	record Standing(Access access, StaffRole role) {
	}

	/** Lo que puede hacer en la sala de esa cohorte, sin la sala (que quizás todavía no existe). 404 o 403 si no. */
	public Access cohortAccess(UUID cohortId, AuthenticatedUser user) {
		return standing(cohortSummary(cohortId), user).access();
	}

	/** Para leer, pidiendo la sala por su id: 404 si no existe o no es de quien pide, 403 si es de otro. */
	public Resolved resolve(UUID roomId, AuthenticatedUser user) {
		Room room = roomId == null ? null : rooms.findById(roomId).orElse(null);
		if (room == null) {
			throw notFound();
		}
		if (!room.isCohort()) {
			// Los directos son de la tarea siguiente: hasta entonces no hay ninguno que resolver.
			throw notFound();
		}
		CohortSummary cohort = cohortSummary(room.cohortId());
		Standing standing = standing(cohort, user);
		return new Resolved(room, cohort, standing.access(), standing.role());
	}

	/**
	 * Para escribir, con la sala ya bloqueada y releída: primero toma la cohorte para compartir hasta el final de la
	 * transacción de quien llama (que tiene que poder escribir), y recién después lee de {@code courses} el estado y el
	 * papel. Así lo que decide es lo de después de esperar, y lo que lee no puede cambiar hasta que quien llama
	 * confirme. Un alumno que ya no cursa es 403; una cohorte archivada es 409 {@code COHORT_ARCHIVED}; sin lugar en la
	 * sala (el administrador que la lee para moderar), 403.
	 *
	 * <p>La cohorte no se lee antes: leerla antes de esperar deja en la transacción una entity con el estado de antes,
	 * y la consulta con bloqueo que viene después, si el estado cambió, falla con "conflicting version".
	 */
	public Access resolveForWrite(Room room, AuthenticatedUser user) {
		UUID cohortId = room.cohortId();
		boolean staff = memberships.staffRole(cohortId, user.accountId()).isPresent();
		boolean confirmed = staff ? memberships.confirmOpen(cohortId) : memberships.confirmStudying(cohortId, user.accountId());
		Access access = standing(cohortSummary(cohortId), user).access();
		if (!access.isMember()) {
			throw forbidden();
		}
		if (!access.canWrite()) {
			throw readOnly(access.readOnlyReason());
		}
		if (!confirmed) {
			// Lo que courses confirmó y lo que las consultas dicen no coinciden: una cohorte que se movió en el medio.
			throw readOnly(ReadOnlyReason.COHORT_ARCHIVED);
		}
		return access;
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
