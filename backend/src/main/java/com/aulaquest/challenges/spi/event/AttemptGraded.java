package com.aulaquest.challenges.spi.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ClosedBy;

/**
 * Un intento quedó corregido. {@code xpAwarded} es la XP que ganó ({@code roadmap} la suma al leer los resultados);
 * {@code lifeLost}, si perdió la vida que tenía en juego; {@code attemptKind}, si era de recuperación, y
 * {@code lifeRecovered}, si devolvió una vida.
 */
public record AttemptGraded(UUID organizationId, UUID cohortId, UUID challengeId, UUID attemptId, UUID studentId,
		int number, ChallengeKind challengeKind, BigDecimal score, boolean passed, ClosedBy closedBy, int coinsAwarded,
		int xpAwarded, boolean lifeLost, AttemptKind attemptKind, boolean lifeRecovered, Instant occurredAt) {
}
