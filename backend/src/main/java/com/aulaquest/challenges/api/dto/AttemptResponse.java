package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.application.AttemptDetails;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ClosedBy;

/** Un intento, sin preguntas ni respuestas: son del contenido ({@code theoretical}). */
public record AttemptResponse(UUID id, UUID challengeId, int number, AttemptStatus status, boolean lifeAtStake,
		Instant openedAt, Instant expiresAt, Instant closedAt, ClosedBy closedBy, BigDecimal score, Boolean passed,
		Integer coinsAwarded, Integer xpAwarded, Boolean lifeLost, AttemptKind attemptKind, Boolean lifeRecovered) {

	public static AttemptResponse of(AttemptDetails attempt) {
		return new AttemptResponse(attempt.id(), attempt.challengeId(), attempt.number(), attempt.status(),
				attempt.lifeAtStake(), attempt.openedAt(), attempt.expiresAt(), attempt.closedAt(), attempt.closedBy(),
				attempt.score(), attempt.passed(), attempt.coinsAwarded(), attempt.xpAwarded(), attempt.lifeLost(),
				attempt.attemptKind(), attempt.lifeRecovered());
	}
}
