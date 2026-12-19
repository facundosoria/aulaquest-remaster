package com.aulaquest.challenges.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.application.ChallengeDetails;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.Difficulty;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.CorrectionRelease;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Un desafío. Al personal le llega {@code retries}; al alumno, {@code freeAttemptsLeft} en su lugar: el
 * campo que no le toca no viaja.
 */
public record ChallengeResponse(UUID id, UUID cohortId, ChallengeKind kind, ChallengeStatus status, String title,
		String description, Difficulty difficulty, boolean mandatory,
		@JsonInclude(JsonInclude.Include.NON_NULL) Integer retries,
		@JsonInclude(JsonInclude.Include.NON_NULL) Integer freeAttemptsLeft, int approvalThreshold,
		Integer timeLimitMinutes, Instant dueAt, Integer coins, Integer xp, CountedAttempt countedAttempt,
		CorrectionRelease correctionRelease, Integer versionNumber, Instant createdAt, Instant publishedAt,
		Instant archivedAt) {

	public static ChallengeResponse of(ChallengeDetails details) {
		return new ChallengeResponse(details.id(), details.cohortId(), details.kind(), details.status(), details.title(),
				details.description(), details.difficulty(), details.mandatory(), details.retries(),
				details.freeAttemptsLeft(), details.approvalThreshold(), details.timeLimitMinutes(), details.dueAt(),
				details.coins(), details.xp(), details.countedAttempt(), details.correctionRelease(),
				details.versionNumber(), details.createdAt(), details.publishedAt(), details.archivedAt());
	}
}
