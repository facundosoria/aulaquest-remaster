package com.aulaquest.community.application;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.CommunityPermissions;
import com.aulaquest.community.domain.CommunityRole;
import com.aulaquest.community.domain.CommunityStanding;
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
 * El único punto que decide el acceso a la comunidad de una cohorte: le pregunta a {@code courses} en el momento
 * (la cohorte, el papel de quien pide, si cursa) y devuelve su {@link CommunityStanding}, o lanza 404 o 403. Ningún
 * otro servicio le pregunta a {@code courses} por su cuenta, y {@code community} no escucha ningún evento de
 * {@code courses}: un aviso de archivo o de retiro que se pierda no deja escribir en una cohorte archivada ni a un
 * alumno dado de baja.
 *
 * <ul>
 *   <li>La comunidad existe mientras {@code CohortDirectory} encuentre la cohorte y esté activa o archivada: una
 *       cohorte inexistente, de otra organización, en borrador o dada de baja es 404 para cualquiera.</li>
 *   <li>El papel: el administrador y el gestor de la organización ({@code community.cohorts.oversee}) moderan en
 *       cualquier cohorte; si no, el gestor o docente de la cohorte modera, el docente de solo lectura participa y
 *       ve el registro, y el alumno validado es miembro. Una cuenta sin lugar en la cohorte es 403.</li>
 *   <li>Archivada es solo lectura: {@link CommunityStanding#readOnly()}; escribir con eso es 409
 *       ({@link #requireWritable}).</li>
 * </ul>
 *
 * <p><b>Se llama una vez por transacción y después de los bloqueos de filas</b>: lo que {@code courses} devuelve
 * sale de una entity que Hibernate deja cargada en la transacción, y una segunda consulta devolvería la misma con
 * el estado de antes de esperar (como {@code market.MarketGuard}). Para escribir, un alumno además pasa por
 * {@code CohortMemberships.confirmStudying}, y el personal por {@code CohortMemberships.confirmOpen}: los dos toman
 * la cohorte para compartir y la ordenan contra un archivo en curso ({@link #resolveForWrite}), así que nada que
 * escriba nadie en la comunidad confirma después de que la cohorte se archivó.
 */
@Component
public class CommunityAccess {

	private final CohortDirectory directory;
	private final CohortMemberships memberships;

	CommunityAccess(CohortDirectory directory, CohortMemberships memberships) {
		this.directory = directory;
		this.memberships = memberships;
	}

	/** Para leer: 404 si no hay comunidad, 403 si no es de ella. */
	public Resolved resolve(UUID cohortId, AuthenticatedUser user) {
		CohortSummary cohort = cohortId == null ? null : directory.find(cohortId).orElse(null);
		if (cohort == null || cohort.status() == CohortStatus.DRAFT) {
			throw notFound();
		}
		CommunityRole role = role(cohortId, user).orElseThrow(CommunityAccess::forbidden);
		return new Resolved(cohort, new CommunityStanding(role, cohort.status() == CohortStatus.ARCHIVED,
				user.permissions()));
	}

	/**
	 * Para escribir: lo de {@link #resolve} y la cohorte tomada para compartir hasta el final de la transacción de
	 * quien llama (que tiene que poder escribir). Si el alumno ya no cursa, es 403; si la cohorte se archivó mientras
	 * tanto, es 409 para cualquiera. Si ya estaba archivada al leerla, el servicio decide (403 si no le toca, 409 si
	 * sí): no hay archivo en curso contra el cual ordenarse.
	 */
	public Resolved resolveForWrite(UUID cohortId, AuthenticatedUser user) {
		Resolved resolved = resolve(cohortId, user);
		if (resolved.standing().role() == CommunityRole.MEMBER
				&& !memberships.confirmStudying(cohortId, user.accountId())) {
			// Una consulta que lee la base: la cohorte que cargó resolve sigue en la transacción con el estado de
			// antes de esperar, y diría "activa" aunque se haya archivado.
			if (memberships.isValidatedStudent(cohortId, user.accountId())) {
				throw readOnly();
			}
			throw forbidden();
		}
		if (resolved.standing().role() != CommunityRole.MEMBER && !resolved.standing().readOnly()
				&& !memberships.confirmOpen(cohortId)) {
			throw readOnly();
		}
		return resolved;
	}

	/** Escribir en una cohorte archivada es 409. */
	public static void requireWritable(CommunityStanding standing) {
		if (standing.readOnly()) {
			throw readOnly();
		}
	}

	private Optional<CommunityRole> role(UUID cohortId, AuthenticatedUser user) {
		if (user.has(CommunityPermissions.COHORTS_OVERSEE)) {
			return Optional.of(CommunityRole.MODERATOR);
		}
		if (user.has(CommunityPermissions.MODERATION_READ)) {
			Optional<StaffRole> staff = memberships.staffRole(cohortId, user.accountId());
			if (staff.isPresent()) {
				return Optional.of(staff.get().canWrite() ? CommunityRole.MODERATOR : CommunityRole.READ_ONLY_STAFF);
			}
		}
		return memberships.isValidatedStudent(cohortId, user.accountId()) ? Optional.of(CommunityRole.MEMBER)
				: Optional.empty();
	}

	static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa comunidad.");
	}

	static ProblemException forbidden() {
		return new ProblemException(ProblemType.FORBIDDEN, "No tiene permiso para esta operación en esta comunidad.");
	}

	static ProblemException readOnly() {
		return new ProblemException(ProblemType.COMMUNITY_READ_ONLY, "La cohorte está archivada: la comunidad es de solo lectura.");
	}

	/** La cohorte y lo que puede hacer en ella quien pide. */
	public record Resolved(CohortSummary cohort, CommunityStanding standing) {
	}
}
