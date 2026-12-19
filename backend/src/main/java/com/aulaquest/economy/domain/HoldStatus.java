package com.aulaquest.economy.domain;

/** En qué está una vida en juego. */
public enum HoldStatus {
	PENDING,
	/** Se perdió: el intento se desaprobó. Tiene su asiento {@code CHALLENGE_DEBIT}. */
	COMMITTED,
	/** Se devolvió sin asiento. */
	RELEASED
}
