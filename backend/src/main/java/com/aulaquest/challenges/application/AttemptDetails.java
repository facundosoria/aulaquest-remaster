package com.aulaquest.challenges.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ClosedBy;

/**
 * Un intento, sin preguntas ni respuestas (son del contenido). {@code gradingPending}: abierto y en corrección.
 */
public record AttemptDetails(UUID id, UUID challengeId, UUID studentId, int number, AttemptStatus status,
		boolean lifeAtStake, Instant openedAt, Instant expiresAt, Instant closedAt, ClosedBy closedBy, BigDecimal score,
		Boolean passed, Integer coinsAwarded, Integer xpAwarded, Boolean lifeLost, AttemptKind attemptKind,
		Boolean lifeRecovered, boolean gradingPending, GradeNotice gradeNotice, Instant annulledAt) {

	/** Lo que ve el alumno de lo suyo: sin el aviso. */
	static AttemptDetails of(Attempt attempt) {
		return of(attempt, null);
	}

	static AttemptDetails of(Attempt attempt, GradeNotice gradeNotice) {
		return new AttemptDetails(attempt.id(), attempt.challengeId(), attempt.studentId(), attempt.number(),
				attempt.status(), attempt.lifeAtStake(), attempt.openedAt(), attempt.expiresAt(), attempt.closedAt(),
				attempt.closedBy(), attempt.score(), attempt.passed(), attempt.coinsAwarded(), attempt.xpAwarded(),
				attempt.lifeLost(), attempt.kind(), attempt.lifeRecovered(), attempt.isGradingPending(), gradeNotice,
				attempt.annulledAt());
	}
}
