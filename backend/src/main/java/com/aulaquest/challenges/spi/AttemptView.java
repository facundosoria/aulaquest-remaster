package com.aulaquest.challenges.spi;

import java.time.Instant;
import java.util.UUID;

/**
 * Lo que otro módulo ve de un intento. {@code closedAt} y {@code passed} son {@code null} mientras está
 * abierto; {@code passed} también si se canceló.
 */
public record AttemptView(UUID attemptId, UUID challengeId, UUID cohortId, UUID studentId, AttemptStatus status,
		Instant closedAt, Boolean passed) {
}
