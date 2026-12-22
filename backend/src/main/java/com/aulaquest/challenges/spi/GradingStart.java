package com.aulaquest.challenges.spi;

/** Lo que contesta el contenido cuando se entrega o vence un intento ({@link ChallengeContent#startGrading}). */
public enum GradingStart {
	/** La nota ya está: {@link ChallengeContent#grade} puede contestar y el intento se cierra en esa transacción. */
	READY,
	/**
	 * Todavía no: el contenido arrancó la corrección en esa transacción y avisa con
	 * {@link AttemptCompletion#complete} cuando la nota esté. El intento sigue abierto, en corrección.
	 */
	PENDING
}
