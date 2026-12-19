package com.aulaquest.challenges.domain.rules;

import com.aulaquest.challenges.spi.ChallengeResultStatus;

/**
 * El estado del resultado de un alumno en un desafío: aprobado si aprobó alguno; desaprobado si usó
 * los intentos gratis corregidos sin aprobar; si no, en curso. Cambia respecto del viejo, que tenía
 * cuatro estados ({@code ec/shared/domain/enums/ChallengeProgressStatus.java:8-14}) y contaba los
 * intentos contra {@code 1 + retries} ({@code ec/attempts/events/ClosureEventMappings.java:88}).
 */
public final class ResultStatus {

	private ResultStatus() {
	}

	/** @param graded los intentos corregidos (los cancelados no cuentan) */
	public static ChallengeResultStatus of(boolean passedAny, int graded, int retries) {
		if (passedAny) {
			return ChallengeResultStatus.PASSED;
		}
		return graded >= AttemptBudget.freeAttempts(retries) ? ChallengeResultStatus.FAILED
				: ChallengeResultStatus.IN_PROGRESS;
	}
}
