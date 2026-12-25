package com.aulaquest.theoretical.application;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.theoretical.domain.TheoreticalAccess;
import org.springframework.stereotype.Component;

/**
 * Trae una cohorte de {@code courses} y arma el {@link TheoreticalAccess} de quien pide. Una cohorte que no
 * existe o es de otra organización es 404; una que no es para él, 403.
 */
@Component
class TheoreticalGuard {

	private final CohortDirectory directory;
	private final CohortMemberships memberships;

	TheoreticalGuard(CohortDirectory directory, CohortMemberships memberships) {
		this.directory = directory;
		this.memberships = memberships;
	}

	CohortSummary require(UUID cohortId, AuthenticatedUser user, Predicate<TheoreticalAccess> allowed) {
		CohortSummary cohort = directory.find(cohortId)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa cohorte."));
		if (!allowed.test(access(cohortId, user))) {
			throw forbidden();
		}
		return cohort;
	}

	/**
	 * Como {@link #require}, y además la cohorte no puede estar archivada: su banco y sus desafíos no se tocan. Corre en
	 * la transacción de quien escribe y deja la cohorte tomada para compartir, así un archivo a la vez no se cruza.
	 */
	CohortSummary requireWritable(UUID cohortId, AuthenticatedUser user, Predicate<TheoreticalAccess> allowed) {
		CohortSummary cohort = require(cohortId, user, allowed);
		if (!memberships.confirmOpen(cohortId)) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada.");
		}
		return cohort;
	}

	TheoreticalAccess access(UUID cohortId, AuthenticatedUser user) {
		Optional<StaffRole> role = memberships.staffRole(cohortId, user.accountId());
		return new TheoreticalAccess(role, user.permissions());
	}

	static ProblemException forbidden() {
		return new ProblemException(ProblemType.FORBIDDEN, "No tiene permiso para esta operación en esta cohorte.");
	}
}
