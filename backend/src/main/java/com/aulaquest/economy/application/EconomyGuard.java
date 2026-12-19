package com.aulaquest.economy.application;

import java.util.UUID;
import java.util.function.Predicate;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.economy.domain.EconomyAccess;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Component;

/**
 * Trae una cohorte de {@code courses} y revisa con {@link EconomyAccess} que quien pide pueda hacer lo
 * que pide. Una cohorte que no existe, de otra organización o dada de baja es 404; una de la
 * organización que no es para él, 403.
 */
@Component
class EconomyGuard {

	private final CohortDirectory directory;
	private final CohortMemberships memberships;

	EconomyGuard(CohortDirectory directory, CohortMemberships memberships) {
		this.directory = directory;
		this.memberships = memberships;
	}

	Guarded require(UUID cohortId, AuthenticatedUser user, Predicate<EconomyAccess> allowed) {
		CohortSummary cohort = directory.find(cohortId)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa cohorte."));
		EconomyAccess access = new EconomyAccess(memberships.staffRole(cohortId, user.accountId()), user.permissions());
		if (!allowed.test(access)) {
			throw new ProblemException(ProblemType.FORBIDDEN, "No tiene permiso para esta operación en esta cohorte.");
		}
		return new Guarded(cohort, access);
	}

	record Guarded(CohortSummary cohort, EconomyAccess access) {
	}
}
