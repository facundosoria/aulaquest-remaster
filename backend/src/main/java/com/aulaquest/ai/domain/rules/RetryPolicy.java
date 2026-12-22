package com.aulaquest.ai.domain.rules;

import java.time.Duration;
import java.util.Objects;

/**
 * Cuándo se vuelve a intentar: solo ante un error de conexión, un 429 o un 5xx, hasta {@code maxAttempts}
 * intentos, y solo si después de esperar {@code backoff} todavía queda plazo.
 */
public record RetryPolicy(int maxAttempts, Duration backoff) {

	public RetryPolicy {
		Objects.requireNonNull(backoff, "Falta la espera entre intentos");
		if (maxAttempts < 1 || backoff.isNegative()) {
			throw new IllegalArgumentException("Hace falta al menos un intento y una espera no negativa");
		}
	}

	/** @param attempts los intentos ya hechos; {@code remaining} es lo que queda del plazo */
	public boolean retries(FailureKind failure, int attempts, Duration remaining) {
		boolean transitory = switch (failure) {
			case CONNECTION, HTTP_429, HTTP_5XX -> true;
			case NOT_CONFIGURED, TIMEOUT, HTTP_4XX, HTTP_REJECTED, INVALID_REPLY, EMPTY_REPLY -> false;
		};
		return transitory && attempts < maxAttempts && remaining.compareTo(backoff) > 0;
	}
}
