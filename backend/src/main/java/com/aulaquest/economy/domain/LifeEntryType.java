package com.aulaquest.economy.domain;

/** Los tipos de asiento del libro de vidas. */
public enum LifeEntryType {
	/** Las vidas iniciales de {@code PAR-12}, al abrir la cuenta. */
	INITIAL_CREDIT,
	/** Vidas compradas en el mercado. */
	PURCHASE_CREDIT,
	/** La vida en juego que se pierde al desaprobar un desafío: siempre una. */
	CHALLENGE_DEBIT,
	/** La vida que devuelve aprobar un intento de recuperación ({@code ChallengeStakes.recoverLife}): siempre una. */
	RECOVERY_CREDIT,
	/** La vida que se devuelve al corregir la nota de un intento, o al anularlo: siempre una. */
	CHALLENGE_ADJUST_CREDIT,
	/** La que se saca al corregirla: siempre una. */
	CHALLENGE_ADJUST_DEBIT;

	/** Si esa cantidad vale para este tipo: los débitos son siempre -1; la recuperación y el ajuste que da, +1; los demás suman. */
	public boolean admits(int quantity) {
		return switch (this) {
			case CHALLENGE_DEBIT, CHALLENGE_ADJUST_DEBIT -> quantity == -1;
			case RECOVERY_CREDIT, CHALLENGE_ADJUST_CREDIT -> quantity == 1;
			default -> quantity > 0;
		};
	}
}
