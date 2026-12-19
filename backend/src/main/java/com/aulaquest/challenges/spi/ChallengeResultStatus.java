package com.aulaquest.challenges.spi;

/** Cómo le va a un alumno en un desafío. Sin intentos no hay resultado. */
public enum ChallengeResultStatus {
	/** Tiene intentos, no aprobó y le quedan gratis. */
	IN_PROGRESS,
	/** Aprobó alguno. */
	PASSED,
	/** Usó los gratis sin aprobar; con una vida en juego todavía puede pasar a aprobado. */
	FAILED
}
