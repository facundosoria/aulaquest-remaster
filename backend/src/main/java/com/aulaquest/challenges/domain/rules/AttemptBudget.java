package com.aulaquest.challenges.domain.rules;

/**
 * Cuántos intentos son gratis y desde cuál se pone una vida en juego. Los primeros {@code 1 + retries}
 * son gratis; desde el siguiente, cada intento pone una vida, salvo que el alumno ya haya aprobado el
 * desafío: uno que no puede ganar nada tampoco arriesga nada
 * ({@code ec/attempts/service/AttemptOpeningTransactions.java:743-757}). El viejo la ponía desde el
 * intento {@code 1 + retries} ({@code :756}); acá manda el criterio 10 de la spec ({@code PLAN.md}
 * §11 n.º 138).
 */
public final class AttemptBudget {

	private AttemptBudget() {
	}

	/** @param number el número del intento, desde 1 */
	public static boolean lifeAtStake(int number, int retries, boolean alreadyPassed) {
		if (number < 1 || retries < 0) {
			throw new IllegalArgumentException("Intento " + number + " con " + retries + " reintentos");
		}
		return !alreadyPassed && number > freeAttempts(retries);
	}

	/** Los intentos gratis que le quedan después de abrir {@code opened}. */
	public static int freeAttemptsLeft(int opened, int retries) {
		return Math.max(0, freeAttempts(retries) - opened);
	}

	/** Los gratis de un desafío: el primero y los reintentos. */
	public static int freeAttempts(int retries) {
		return 1 + retries;
	}
}
