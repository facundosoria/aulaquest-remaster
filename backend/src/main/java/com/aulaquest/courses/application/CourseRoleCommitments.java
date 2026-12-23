package com.aulaquest.courses.application;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.Enrollments;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.identity.spi.RoleCommitments;
import org.springframework.stereotype.Component;

/** Lo que ata una cuenta a su rol: dar una cohorte sin archivar, o estar inscripta en una. */
@Component
class CourseRoleCommitments implements RoleCommitments {

	private final Cohorts cohorts;
	private final Enrollments enrollments;

	CourseRoleCommitments(Cohorts cohorts, Enrollments enrollments) {
		this.cohorts = cohorts;
		this.enrollments = enrollments;
	}

	@Override
	public Optional<String> holdingRoleOf(UUID accountId) {
		if (cohorts.teachesUnarchived(accountId, CohortStatus.ARCHIVED)) {
			return Optional.of("La cuenta da una cohorte sin archivar: quitala de la cohorte antes de cambiar su rol.");
		}
		if (enrollments.studiesUnarchived(accountId, EnrollmentService.PLACE_HOLDING, CohortStatus.ARCHIVED)) {
			return Optional.of("La cuenta está inscripta en una cohorte: retirala antes de cambiar su rol.");
		}
		return Optional.empty();
	}
}
