package com.aulaquest.challenges.spi.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeResultStatus;

/**
 * El resultado de un alumno en un desafío cambió de estado. {@code previousStatus} es {@code null} en su
 * primer intento; {@code countedScore}, la nota que cuenta, o {@code null} si todavía no hay.
 */
public record ChallengeResultChanged(UUID organizationId, UUID cohortId, UUID challengeId, UUID studentId,
		ChallengeResultStatus previousStatus, ChallengeResultStatus status, BigDecimal countedScore,
		Instant occurredAt) {
}
