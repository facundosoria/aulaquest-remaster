package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.application.ResultDetails;
import com.aulaquest.challenges.spi.ChallengeResultStatus;

/** El resultado de un alumno en un desafío. Nombre y legajo solo para el personal. */
public record ResultResponse(UUID challengeId, UUID studentId, String firstNames, String lastNames,
		String studentNumber, ChallengeResultStatus status, int attempts, BigDecimal countedScore, Instant firstPassedAt,
		Instant lastAttemptAt) {

	public static ResultResponse of(ResultDetails result) {
		return new ResultResponse(result.challengeId(), result.studentId(), result.firstNames(), result.lastNames(),
				result.studentNumber(), result.status(), result.attempts(), result.countedScore(), result.firstPassedAt(),
				result.lastAttemptAt());
	}
}
