package com.aulaquest.courses.application;

import java.util.UUID;
import java.util.function.Predicate;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.Enrollments;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Component;

/**
 * Trae una cohorte y revisa que quien pide pueda hacer lo que pide, con {@link CohortAccess}. Una
 * cohorte de otra organización o dada de baja no existe (404); una que existe pero no es para él es
 * 403, como el sistema viejo.
 */
@Component
class CohortGuard {

	private final Cohorts cohorts;
	private final Enrollments enrollments;

	private final ProfessorAccounts professors;

	CohortGuard(Cohorts cohorts, Enrollments enrollments, ProfessorAccounts professors) {
		this.professors = professors;
		this.cohorts = cohorts;
		this.enrollments = enrollments;
	}

	/** Una cohorte de la organización con su acceso, sin revisar nada más. */
	Guarded find(UUID cohortId, AuthenticatedUser user) {
		Cohort cohort = cohorts.findByIdAndActiveTrue(cohortId).orElseThrow(CohortGuard::notFound);
		return new Guarded(cohort, accessTo(cohort, user));
	}

	Guarded require(UUID cohortId, AuthenticatedUser user, Predicate<CohortAccess> allowed) {
		return check(find(cohortId, user), allowed);
	}

	/** Lo mismo, con la fila bloqueada hasta el final de la transacción ({@link Cohorts#findForUpdateByIdAndActiveTrue}). */
	Guarded requireLocked(UUID cohortId, AuthenticatedUser user, Predicate<CohortAccess> allowed) {
		Cohort cohort = cohorts.findForUpdateByIdAndActiveTrue(cohortId).orElseThrow(CohortGuard::notFound);
		return check(new Guarded(cohort, accessTo(cohort, user)), allowed);
	}

	/** Para escribir el material: la cohorte bloqueada, con permiso y sin archivar (409). */
	void requireWritableContents(UUID cohortId, AuthenticatedUser user) {
		requireNotArchived(requireLocked(cohortId, user, CohortAccess::canWriteContents));
	}

	/** Lo mismo sin bloquear: solo para rechazar temprano. */
	void checkWritableContents(UUID cohortId, AuthenticatedUser user) {
		requireNotArchived(require(cohortId, user, CohortAccess::canWriteContents));
	}

	private static void requireNotArchived(Guarded guarded) {
		if (guarded.cohort().status() == CohortStatus.ARCHIVED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: su material no cambia.");
		}
	}

	CohortAccess accessTo(Cohort cohort, AuthenticatedUser user) {
		boolean student = enrollments.existsByCohortIdAndAccountIdAndActiveTrueAndStatus(cohort.id(), user.accountId(),
				EnrollmentStatus.VALIDATED);
		return new CohortAccess(professors.roleIn(cohort, user.accountId()), student, user.permissions());
	}

	static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa cohorte.");
	}

	private static Guarded check(Guarded guarded, Predicate<CohortAccess> allowed) {
		if (!allowed.test(guarded.access())) {
			throw new ProblemException(ProblemType.FORBIDDEN, "No tiene permiso para esta operación en esta cohorte.");
		}
		return guarded;
	}

	record Guarded(Cohort cohort, CohortAccess access) {
	}
}
