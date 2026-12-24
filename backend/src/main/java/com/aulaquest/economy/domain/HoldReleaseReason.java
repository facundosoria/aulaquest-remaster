package com.aulaquest.economy.domain;

/** Por qué se devolvió una vida en juego. */
public enum HoldReleaseReason {
	PASSED,
	/** El intento se canceló. */
	CANCELLED,
	/** La cuenta se cerró (retiro o archivo), como el viejo ({@code ACCOUNT_DEACTIVATED}, {@code acc-mig/V6__create_life_holds.sql:14}). */
	ACCOUNT_CLOSED,
	/** Desaprobado, pero el desafío ya estaba aprobado en otro intento. */
	ALREADY_PASSED
}
