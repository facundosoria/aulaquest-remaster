package com.aulaquest.challenges.spi.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ClosedBy;

/**
 * Un intento quedó corregido. {@code xpAwarded} es la XP que ganó (la acredita {@code roadmap});
 * {@code lifeLost}, si perdió la vida que tenía en juego.
 */
public record AttemptGraded(UUID organizationId, UUID cohortId, UUID challengeId, UUID attemptId, UUID studentId,
		int number, ChallengeKind challengeKind, BigDecimal score, boolean passed, ClosedBy closedBy, int coinsAwarded,
		int xpAwarded, boolean lifeLost, Instant occurredAt) {
}
