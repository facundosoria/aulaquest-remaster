package com.aulaquest.theoretical.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.theoretical.application.PendingGrading;

public record GradingSummaryResponse(UUID attemptId, UUID challengeId, String challengeTitle, UUID studentId,
		String studentName, Instant submittedAt, int openQuestions, PendingGrading.State state) {

	public static GradingSummaryResponse of(PendingGrading row) {
		return new GradingSummaryResponse(row.attemptId(), row.challengeId(), row.challengeTitle(), row.studentId(),
				row.studentName(), row.submittedAt(), row.openQuestions(), row.state());
	}
}
