package com.aulaquest.economy.spi;

/**
 * Qué pasa con la vida de un intento al corregir su nota. Por ahora {@code economy} solo admite
 * {@link #UNTOUCHED}; las demás llegan con {@code challenges-notas/T10}.
 */
public enum LifeOutcome {
	LOST,
	NOT_LOST,
	RECOVERED,
	NOT_RECOVERED,
	UNTOUCHED
}
