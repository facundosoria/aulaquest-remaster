package com.aulaquest.reporting.application;

import java.util.UUID;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.reporting.domain.CohortReportAccess;
import org.springframework.stereotype.Component;

/**
 * Trae una cohorte y revisa que quien pide pueda ver sus reportes ({@link CohortReportAccess}). Una
 * cohorte que no existe, de otra organización o dada de baja es 404; una de la organización donde no
 * está asignado, 403.
 */
@Component
class CohortReportGuard {

	private final CohortDirectory directory;
	private final CohortMemberships memberships;

	CohortReportGuard(CohortDirectory directory, CohortMemberships memberships) {
		this.directory = directory;
		this.memberships = memberships;
	}

	CohortSummary require(UUID cohortId, AuthenticatedUser user) {
		CohortSummary cohort = directory.find(cohortId).orElseThrow(CohortReportGuard::notFound);
		boolean allowed = CohortReportAccess.seesAll(user.permissions()) || CohortReportAccess.canSee(
				user.permissions(), user.role(), memberships.staffRole(cohortId, user.accountId()));
		if (!allowed) {
			throw new ProblemException(ProblemType.FORBIDDEN, "No tiene acceso a los reportes de esta cohorte.");
		}
		return cohort;
	}

	/** Solo que exista en la organización: para quien maneja los umbrales de cualquiera. */
	CohortSummary find(UUID cohortId) {
		return directory.find(cohortId).orElseThrow(CohortReportGuard::notFound);
	}

	static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa cohorte.");
	}
}
