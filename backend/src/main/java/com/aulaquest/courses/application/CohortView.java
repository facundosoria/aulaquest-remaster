package com.aulaquest.courses.application;

import java.time.LocalDate;
import java.util.UUID;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.rules.EnrollmentRules;
import com.aulaquest.courses.spi.CohortStatus;

/**
 * Una cohorte vista por alguien.
 *
 * @param invitationCode solo para el personal; {@code null} para quien la cursa, o si todavía no tiene
 * @param myRole su papel en la cohorte, {@code STUDENT} si la cursa, o {@code null}
 */
public record CohortView(UUID id, UUID courseBaseId, String courseBaseName, String displayName, CohortStatus status,
		LocalDate startDate, LocalDate endDate, LocalDate enrollmentStartDate, LocalDate enrollmentDeadline,
		Integer maxStudents, String invitationCode, String myRole) {

	static CohortView of(Cohort cohort, CohortAccess access) {
		EnrollmentRules rules = cohort.enrollmentRules();
		String code = access.seesInvitationCode() && cohort.holdsInvitationCode() ? cohort.invitationCode() : null;
		return new CohortView(cohort.id(), cohort.courseBase().id(), cohort.courseBase().name(), cohort.displayName(),
				cohort.status(), cohort.startDate(), cohort.endDate(), rules.opensOn(), rules.closesOn(),
				rules.maxStudents(), code, access.myRole());
	}
}
