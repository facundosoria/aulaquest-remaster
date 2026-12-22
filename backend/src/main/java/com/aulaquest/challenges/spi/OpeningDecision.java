package com.aulaquest.challenges.spi;

import java.util.Objects;

/**
 * Lo que responde una condición de apertura: deja abrir (un intento {@link AttemptKind#NORMAL} o
 * {@link AttemptKind#RECOVERY}) o lo niega con un motivo corto, que viaja en el 409 {@code challenge-locked}
 * ({@code reason}).
 */
public record OpeningDecision(boolean allowed, String reason, AttemptKind kind) {

	public OpeningDecision {
		if (allowed == (reason != null)) {
			throw new IllegalArgumentException("Deja abrir sin motivo, o niega con uno");
		}
		if (allowed) {
			Objects.requireNonNull(kind);
		}
	}

	public static OpeningDecision allow() {
		return new OpeningDecision(true, null, AttemptKind.NORMAL);
	}

	public static OpeningDecision allowRecovery() {
		return new OpeningDecision(true, null, AttemptKind.RECOVERY);
	}

	/** @param reason un código corto en mayúsculas, como {@code RULE_NOT_MET} */
	public static OpeningDecision deny(String reason) {
		if (reason == null || reason.isBlank()) {
			throw new IllegalArgumentException("Niega con un motivo");
		}
		return new OpeningDecision(false, reason, null);
	}
}
