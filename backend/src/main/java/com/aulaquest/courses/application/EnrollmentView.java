package com.aulaquest.courses.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.domain.Enrollment;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.EnrollmentType;
import com.aulaquest.courses.domain.FinalStatus;

/** @param active {@code false}: retirada */
public record EnrollmentView(UUID id, UUID cohortId, UUID accountId, String studentNumber, EnrollmentStatus status,
		EnrollmentType type, Instant enrolledAt, String decisionReason, FinalStatus finalStatus, boolean active) {

	static EnrollmentView of(Enrollment enrollment) {
		return new EnrollmentView(enrollment.id(), enrollment.cohortId(), enrollment.accountId(),
				enrollment.studentNumber(), enrollment.status(), enrollment.type(), enrollment.enrolledAt(),
				enrollment.decisionReason(), enrollment.finalStatus(), enrollment.isActive());
	}
}
