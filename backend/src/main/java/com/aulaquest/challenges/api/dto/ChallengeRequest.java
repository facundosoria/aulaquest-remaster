package com.aulaquest.challenges.api.dto;

import java.time.Instant;

import com.aulaquest.challenges.application.ChallengeInput;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.Difficulty;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.CorrectionRelease;

/** Crear o editar un desafío. En {@code PATCH}, un campo ausente o {@code null} queda como estaba. */
public record ChallengeRequest(ChallengeKind kind, String title, String description, Difficulty difficulty,
		Boolean mandatory, Integer retries, Integer approvalThreshold, Integer timeLimitMinutes, Instant dueAt,
		Integer coins, Integer xp, CountedAttempt countedAttempt, CorrectionRelease correctionRelease) {

	public ChallengeInput input() {
		return new ChallengeInput(kind, title, description, difficulty, mandatory, retries, approvalThreshold,
				timeLimitMinutes, dueAt, coins, xp, countedAttempt, correctionRelease);
	}
}
