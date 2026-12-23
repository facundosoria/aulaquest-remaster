package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.application.ResultDetails;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * El resultado de un alumno en un desafío. Nombre y legajo solo para el personal. {@code gradeNotice}: solo para el
 * personal y junto a la nota automática de un práctico; si no corresponde, el campo no va.
 */
public record ResultResponse(UUID challengeId, UUID studentId, String firstNames, String lastNames,
		String studentNumber, ChallengeResultStatus status, int attempts, BigDecimal countedScore, Instant firstPassedAt,
		Instant lastAttemptAt, @JsonInclude(JsonInclude.Include.NON_NULL) GradeNotice gradeNotice) {

	public static ResultResponse of(ResultDetails result) {
		return new ResultResponse(result.challengeId(), result.studentId(), result.firstNames(), result.lastNames(),
				result.studentNumber(), result.status(), result.attempts(), result.countedScore(), result.firstPassedAt(),
				result.lastAttemptAt(), result.gradeNotice());
	}
}
