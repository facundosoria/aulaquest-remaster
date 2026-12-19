package com.aulaquest.challenges.domain.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Cuándo vence un intento: a los minutos del tiempo por intento o al vencimiento del desafío, lo que
 * llegue antes; sin ninguno de los dos, no vence
 * ({@code ec/attempts/service/AttemptOpeningTransactions.java:966-981}).
 */
public final class AttemptExpiry {

	private AttemptExpiry() {
	}

	/** @return la hora de cierre, o {@code null} si no vence */
	public static Instant expiresAt(Instant openedAt, Integer timeLimitMinutes, Instant dueAt) {
		Objects.requireNonNull(openedAt);
		Instant byTime = timeLimitMinutes == null ? null : openedAt.plus(Duration.ofMinutes(timeLimitMinutes));
		if (byTime == null) {
			return dueAt;
		}
		return dueAt == null || byTime.isBefore(dueAt) ? byTime : dueAt;
	}

	/** Vencido desde su hora de cierre, incluida. */
	public static boolean expired(Instant expiresAt, Instant now) {
		return expiresAt != null && !now.isBefore(expiresAt);
	}
}
