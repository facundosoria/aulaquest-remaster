package com.aulaquest.courses.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.application.EnrollmentView;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.EnrollmentType;
import com.aulaquest.courses.domain.FinalStatus;

/**
 * @param status {@code PENDING}, {@code VALIDATED} o {@code REJECTED}
 * @param finalStatus {@code PROMOTED}, {@code REGULAR}, {@code NOT_REGULAR}, {@code DROPPED_OUT} o {@code null}
 * @param active {@code false}: retirada
 */
public record EnrollmentResponse(UUID id, UUID cohortId, UUID accountId, String studentNumber,
		EnrollmentStatus status, EnrollmentType type, Instant enrolledAt, String decisionReason,
		FinalStatus finalStatus, boolean active) {

	public static EnrollmentResponse of(EnrollmentView view) {
		return new EnrollmentResponse(view.id(), view.cohortId(), view.accountId(), view.studentNumber(),
				view.status(), view.type(), view.enrolledAt(), view.decisionReason(), view.finalStatus(),
				view.active());
	}
}
