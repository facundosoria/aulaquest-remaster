package com.aulaquest.challenges.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.courses.spi.RosterStudent;

/** El resultado de un alumno en un desafío. Nombre y legajo solo en la vista del personal. */
public record ResultDetails(UUID challengeId, UUID studentId, String firstNames, String lastNames,
		String studentNumber, ChallengeResultStatus status, int attempts, BigDecimal countedScore, Instant firstPassedAt,
		Instant lastAttemptAt, GradeNotice gradeNotice) {

	static ResultDetails of(Result result, RosterStudent student, GradeNotice gradeNotice) {
		return new ResultDetails(result.challengeId(), result.studentId(), student == null ? null : student.firstNames(),
				student == null ? null : student.lastNames(), student == null ? null : student.studentNumber(),
				result.status(), result.attempts(), result.countedScore(), result.firstPassedAt(), result.lastAttemptAt(),
				gradeNotice);
	}
}
