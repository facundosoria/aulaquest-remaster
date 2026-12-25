package com.aulaquest.courses.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.application.EnrollmentView;
import com.aulaquest.courses.application.ListedEnrollment;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.EnrollmentType;
import com.aulaquest.courses.domain.FinalStatus;

/**
 * {@link EnrollmentResponse} más los nombres y el correo de la cuenta: solo para la lista de una cohorte.
 */
public record ListedEnrollmentResponse(UUID id, UUID cohortId, UUID accountId, String studentNumber,
		EnrollmentStatus status, EnrollmentType type, Instant enrolledAt, String decisionReason,
		FinalStatus finalStatus, boolean active, String firstNames, String lastNames, String email) {

	public static ListedEnrollmentResponse of(ListedEnrollment listed) {
		EnrollmentView view = listed.enrollment();
		return new ListedEnrollmentResponse(view.id(), view.cohortId(), view.accountId(), view.studentNumber(),
				view.status(), view.type(), view.enrolledAt(), view.decisionReason(), view.finalStatus(),
				view.active(), listed.firstNames(), listed.lastNames(), listed.email());
	}
}
