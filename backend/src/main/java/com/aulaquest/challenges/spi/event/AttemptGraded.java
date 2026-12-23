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
 *
 * <p>{@code occurredAt} es cuándo se corrigió; {@code studentActedAt}, cuándo quedó entregado o vencido: la hora en
 * que se pidió la corrección si el intento esperó, y si no, {@code occurredAt}. Con {@code closedBy}
 * {@code EXPIRY} no es algo que haya hecho el alumno.
 */
public record AttemptGraded(UUID organizationId, UUID cohortId, UUID challengeId, UUID attemptId, UUID studentId,
		int number, ChallengeKind challengeKind, BigDecimal score, boolean passed, ClosedBy closedBy, int coinsAwarded,
		int xpAwarded, boolean lifeLost, AttemptKind attemptKind, boolean lifeRecovered, Instant occurredAt,
		Instant studentActedAt) {

	/** Un intento que no esperó corrección: {@code studentActedAt} es {@code occurredAt}. */
	public AttemptGraded(UUID organizationId, UUID cohortId, UUID challengeId, UUID attemptId, UUID studentId,
			int number, ChallengeKind challengeKind, BigDecimal score, boolean passed, ClosedBy closedBy,
			int coinsAwarded, int xpAwarded, boolean lifeLost, AttemptKind attemptKind, boolean lifeRecovered,
			Instant occurredAt) {
		this(organizationId, cohortId, challengeId, attemptId, studentId, number, challengeKind, score, passed,
				closedBy, coinsAwarded, xpAwarded, lifeLost, attemptKind, lifeRecovered, occurredAt, occurredAt);
	}
}
