package com.aulaquest.market.application;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.market.domain.MarketAccess;
import com.aulaquest.market.domain.MarketPermissions;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Component;

/**
 * Trae una cohorte de {@code courses} y arma el {@link MarketAccess} de quien pide: su papel en la
 * cohorte y si la cursa, preguntados ahora y no recordados de un evento. Una cohorte que no existe, de
 * otra organización o dada de baja es 404; una de la organización que no es para él, 403.
 */
@Component
class MarketGuard {

	private final CohortDirectory directory;
	private final CohortMemberships memberships;

	MarketGuard(CohortDirectory directory, CohortMemberships memberships) {
		this.directory = directory;
		this.memberships = memberships;
	}

	Guarded require(UUID cohortId, AuthenticatedUser user, Predicate<MarketAccess> allowed) {
		Guarded guarded = of(cohortId, user);
		if (!allowed.test(guarded.access())) {
			throw forbidden();
		}
		return guarded;
	}

	Guarded of(UUID cohortId, AuthenticatedUser user) {
		CohortSummary cohort = directory.find(cohortId)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa cohorte."));
		return new Guarded(cohort, access(cohortId, user));
	}

	/** Solo pregunta lo que sus permisos le pueden dar: el papel al personal, la inscripción a quien puede comprar. */
	private MarketAccess access(UUID cohortId, AuthenticatedUser user) {
		Optional<StaffRole> role = user.has(MarketPermissions.OFFERS_READ) || user.has(MarketPermissions.OFFERS_WRITE)
				? memberships.staffRole(cohortId, user.accountId()) : Optional.empty();
		boolean student = (user.has(MarketPermissions.STORE_READ) || user.has(MarketPermissions.ORDERS_PURCHASE))
				&& memberships.isValidatedStudent(cohortId, user.accountId());
		return new MarketAccess(role, student, user.permissions());
	}

	static ProblemException forbidden() {
		return new ProblemException(ProblemType.FORBIDDEN, "No tiene permiso para esta operación en esta cohorte.");
	}

	record Guarded(CohortSummary cohort, MarketAccess access) {
	}
}
