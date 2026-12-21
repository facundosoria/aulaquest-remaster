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
	RECOVERY_CREDIT;

	/** Si esa cantidad vale para este tipo: el débito es siempre -1, la recuperación siempre +1, los demás suman. */
	public boolean admits(int quantity) {
		return switch (this) {
			case CHALLENGE_DEBIT -> quantity == -1;
			case RECOVERY_CREDIT -> quantity == 1;
			default -> quantity > 0;
		};
	}
}
