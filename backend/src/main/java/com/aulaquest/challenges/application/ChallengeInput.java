package com.aulaquest.challenges.application;

import java.time.Instant;

import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.Difficulty;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.CorrectionRelease;

/**
 * Lo que llega para crear o editar un desafío. Al crear, lo que falta toma su valor por defecto; al
 * editar, un campo en {@code null} queda como estaba (como {@code PLAN.md} §11 n.º 57).
 */
public record ChallengeInput(ChallengeKind kind, String title, String description, Difficulty difficulty,
		Boolean mandatory, Integer retries, Integer approvalThreshold, Integer timeLimitMinutes, Instant dueAt,
		Integer coins, Integer xp, CountedAttempt countedAttempt, CorrectionRelease correctionRelease) {
}
