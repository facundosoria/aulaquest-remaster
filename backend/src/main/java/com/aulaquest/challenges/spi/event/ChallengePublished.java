package com.aulaquest.challenges.spi.event;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeKind;

/** Un desafío se publicó: ya admite intentos. */
public record ChallengePublished(UUID organizationId, UUID cohortId, UUID challengeId, ChallengeKind kind,
		boolean mandatory, Instant occurredAt) {
}
