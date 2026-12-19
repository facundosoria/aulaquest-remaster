package com.aulaquest.challenges.spi;

import java.time.Instant;
import java.util.UUID;

/** Lo que otro módulo ve de un desafío. {@code dueAt}: el vencimiento, o {@code null}. */
public record ChallengeSummary(UUID id, UUID cohortId, ChallengeKind kind, ChallengeStatus status, String title,
		boolean mandatory, Instant dueAt) {
}
