package com.aulaquest.roadmap.application;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.roadmap.domain.RoadmapPermissions;
import com.aulaquest.roadmap.domain.RoadmapStanding;
import org.springframework.stereotype.Component;

/**
 * El único punto que decide el acceso a {@code roadmap}: le pregunta a {@code courses} en el momento (la cohorte, el
 * papel de quien pide, si cursa) y decide con {@link RoadmapStanding}, o lanza 404, 403 o 409. Ningún otro servicio de
 * {@code roadmap} le pregunta a {@code courses} por el acceso.
 *
 * <ul>
 *   <li>Una cohorte que no existe, de otra organización o dada de baja es 404 para cualquiera. Una en borrador se puede
 *       armar (el docente prepara el camino antes de abrir la inscripción).</li>
 *   <li>Archivada, el camino se ve pero no se edita: 409 {@code conflict}.</li>
 * </ul>
 *
 * <p><b>Para escribir se llama una vez por transacción y después de bloquear el camino</b>: lo que {@code courses}
 * devuelve sale de una entity que Hibernate deja cargada en la transacción, y una segunda consulta devolvería la misma
 * con lo de antes de esperar. {@link #requireWrite} además pasa por {@code CohortMemberships.confirmOpen}, que toma la
 * cohorte para compartir y la ordena contra un archivo en curso: nada que se escriba en el camino confirma después de
 * que la cohorte se archivó.
 */
@Component
public class RoadmapAccess {

	private final CohortDirectory directory;
	private final CohortMemberships memberships;

	RoadmapAccess(CohortDirectory directory, CohortMemberships memberships) {
		this.directory = directory;
		this.memberships = memberships;
	}

	/** Ver el camino con sus reglas. */
	public CohortSummary requireRead(UUID cohortId, AuthenticatedUser user) {
		CohortSummary cohort = cohort(cohortId);
		if (!standing(cohortId, user, false).canRead()) {
			throw forbidden();
		}
		return cohort;
	}

	/**
	 * Escribir la estructura: 403 sin permiso, 409 si la cohorte está archivada o se archivó mientras tanto. Corre en
	 * la transacción de quien escribe, que tiene que poder escribir, y deja la cohorte tomada para compartir.
	 */
	public CohortSummary requireWrite(UUID cohortId, AuthenticatedUser user) {
		CohortSummary cohort = requireWritable(cohortId, user);
		if (!memberships.confirmOpen(cohortId)) {
			throw archived();
		}
		return cohort;
	}

	/** Lo mismo que {@link #requireWrite} sin tomar la cohorte: para revisar antes de escribir, en una de solo lectura. */
	public CohortSummary requireWritable(UUID cohortId, AuthenticatedUser user) {
		CohortSummary cohort = cohort(cohortId);
		if (!standing(cohortId, user, false).canWrite()) {
			throw forbidden();
		}
		if (cohort.status() == CohortStatus.ARCHIVED) {
			throw archived();
		}
		return cohort;
	}

	/** Ver su propio camino: el alumno validado de la cohorte. */
	public CohortSummary requireOwnProgress(UUID cohortId, AuthenticatedUser user) {
		CohortSummary cohort = cohort(cohortId);
		if (!standing(cohortId, user, true).canSeeOwnProgress()) {
			throw forbidden();
		}
		return cohort;
	}

	/** Ver el camino de un alumno: 403 sin permiso; 404 si el alumno no cursa la cohorte. */
	public CohortSummary requireStudentProgress(UUID cohortId, UUID studentId, AuthenticatedUser user) {
		CohortSummary cohort = cohort(cohortId);
		if (!standing(cohortId, user, false).canSeeStudentProgress()) {
			throw forbidden();
		}
		if (studentId == null || !memberships.isValidatedStudent(cohortId, studentId)) {
			throw new ProblemException(ProblemType.NOT_FOUND, "Ese alumno no cursa la cohorte.");
		}
		return cohort;
	}

	private CohortSummary cohort(UUID cohortId) {
		return (cohortId == null ? Optional.<CohortSummary>empty() : directory.find(cohortId))
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa cohorte."));
	}

	/** Solo pregunta lo que sus permisos le pueden dar: el papel al personal, la inscripción al alumno. */
	private RoadmapStanding standing(UUID cohortId, AuthenticatedUser user, boolean asStudent) {
		boolean staff = user.has(RoadmapPermissions.ROADMAPS_READ) || user.has(RoadmapPermissions.PROGRESS_READ);
		Optional<StaffRole> role = staff ? memberships.staffRole(cohortId, user.accountId()) : Optional.empty();
		boolean student = asStudent && user.has(RoadmapPermissions.PROGRESS_SELF)
				&& memberships.isValidatedStudent(cohortId, user.accountId());
		return new RoadmapStanding(user.permissions(), role, student);
	}

	static ProblemException forbidden() {
		return new ProblemException(ProblemType.FORBIDDEN, "No tiene permiso para esta operación en este camino.");
	}

	static ProblemException archived() {
		return new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: su camino no se edita.");
	}
}
