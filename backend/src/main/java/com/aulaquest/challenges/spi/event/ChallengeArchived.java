package com.aulaquest.challenges.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Un desafío se archivó: no admite intentos nuevos. */
public record ChallengeArchived(UUID organizationId, UUID cohortId, UUID challengeId, Instant occurredAt) {
}
