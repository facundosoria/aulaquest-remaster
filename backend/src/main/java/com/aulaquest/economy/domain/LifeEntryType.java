package com.aulaquest.economy.domain;

/** Los tipos de asiento del libro de vidas. */
public enum LifeEntryType {
	/** Las vidas iniciales de {@code PAR-12}, al abrir la cuenta. */
	INITIAL_CREDIT,
	/** Vidas compradas en el mercado. */
	PURCHASE_CREDIT,
	/** La vida en juego que se pierde al desaprobar un desafío: siempre una. */
	CHALLENGE_DEBIT;

	/** Si esa cantidad vale para este tipo: el débito es siempre -1, los demás suman. */
	public boolean admits(int quantity) {
		return this == CHALLENGE_DEBIT ? quantity == -1 : quantity > 0;
	}
}
