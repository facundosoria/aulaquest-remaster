package com.aulaquest.challenges.spi;

/** De qué tipo es un intento. Lo deciden las condiciones de apertura ({@link AttemptOpeningCondition}). */
public enum AttemptKind {
	/** Como siempre. */
	NORMAL,
	/**
	 * De recuperación (un nodo de recuperación de {@code roadmap}): nunca pone una vida en juego, no da monedas ni XP y
	 * aprobarlo devuelve una vida. Hasta {@code roadmap/T7} se abre como {@link #NORMAL}.
	 */
	RECOVERY
}
