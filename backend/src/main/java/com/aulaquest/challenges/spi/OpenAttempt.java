package com.aulaquest.challenges.spi;

import java.time.Instant;
import java.util.UUID;

/** Un intento abierto. {@code expiresAt}: su hora de cierre, o {@code null} si no vence. */
public record OpenAttempt(UUID attemptId, UUID challengeId, UUID cohortId, UUID studentId, int number,
		Instant expiresAt) {
}
