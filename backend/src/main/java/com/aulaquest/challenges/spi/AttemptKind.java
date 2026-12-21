package com.aulaquest.challenges.spi;

/** De qué tipo es un intento. Lo deciden las condiciones de apertura ({@link AttemptOpeningCondition}). */
public enum AttemptKind {
	/** Como siempre. */
	NORMAL,
	/**
	 * De recuperación (un nodo de recuperación de {@code roadmap}): nunca pone una vida en juego, no da monedas ni XP,
	 * no cuenta para los intentos gratis ni como "ya aprobó", y aprobarlo devuelve una vida
	 * ({@code economy.spi.ChallengeStakes.recoverLife}).
	 */
	RECOVERY
}
