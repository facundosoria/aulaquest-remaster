package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.application.AttemptDetails;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ClosedBy;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Un intento, sin preguntas ni respuestas: son del contenido. {@code gradingPending}: se entregó o venció y sigue
 * {@code OPEN} hasta que el contenido tenga la nota (los prácticos); ya no se escribe en él. {@code gradeNotice}: solo
 * para el personal y junto a la nota automática de un práctico; si no corresponde, el campo no va. {@code annulledAt}:
 * solo en uno anulado; el motivo está en sus revisiones.
 */
public record AttemptResponse(UUID id, UUID challengeId, int number, AttemptStatus status, boolean lifeAtStake,
		Instant openedAt, Instant expiresAt, Instant closedAt, ClosedBy closedBy, BigDecimal score, Boolean passed,
		Integer coinsAwarded, Integer xpAwarded, Boolean lifeLost, AttemptKind attemptKind, Boolean lifeRecovered,
		boolean gradingPending, @JsonInclude(JsonInclude.Include.NON_NULL) GradeNotice gradeNotice,
		@JsonInclude(JsonInclude.Include.NON_NULL) Instant annulledAt) {

	public static AttemptResponse of(AttemptDetails attempt) {
		return new AttemptResponse(attempt.id(), attempt.challengeId(), attempt.number(), attempt.status(),
				attempt.lifeAtStake(), attempt.openedAt(), attempt.expiresAt(), attempt.closedAt(), attempt.closedBy(),
				attempt.score(), attempt.passed(), attempt.coinsAwarded(), attempt.xpAwarded(), attempt.lifeLost(),
				attempt.attemptKind(), attempt.lifeRecovered(), attempt.gradingPending(),
				attempt.gradeNotice(), attempt.annulledAt());
	}
}
