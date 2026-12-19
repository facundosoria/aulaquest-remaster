package com.aulaquest.challenges.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.Difficulty;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.CorrectionRelease;

/**
 * Un desafío como lo ve quien lo pide. El alumno no recibe {@code retries}: recibe
 * {@code freeAttemptsLeft}; el personal, al revés.
 */
public record ChallengeDetails(UUID id, UUID cohortId, ChallengeKind kind, ChallengeStatus status, String title,
		String description, Difficulty difficulty, boolean mandatory, Integer retries, Integer freeAttemptsLeft,
		int approvalThreshold, Integer timeLimitMinutes, Instant dueAt, Integer coins, Integer xp,
		CountedAttempt countedAttempt, CorrectionRelease correctionRelease, Integer versionNumber, Instant createdAt,
		Instant publishedAt, Instant archivedAt) {

	static ChallengeDetails forStaff(Challenge challenge, Integer versionNumber) {
		return of(challenge, versionNumber, challenge.settings().retries(), null);
	}

	static ChallengeDetails forStudent(Challenge challenge, Integer versionNumber, int freeAttemptsLeft) {
		return of(challenge, versionNumber, null, freeAttemptsLeft);
	}

	private static ChallengeDetails of(Challenge challenge, Integer versionNumber, Integer retries, Integer freeLeft) {
		ChallengeSettings settings = challenge.settings();
		return new ChallengeDetails(challenge.id(), challenge.cohortId(), challenge.kind(), challenge.status(),
				challenge.title(), challenge.description(), settings.difficulty(), settings.mandatory(), retries, freeLeft,
				settings.approvalThreshold(), settings.timeLimitMinutes(), settings.dueAt(), settings.coins(),
				settings.xp(), settings.countedAttempt(), settings.correctionRelease(), versionNumber,
				challenge.createdAt(), challenge.publishedAt(), challenge.archivedAt());
	}
}
