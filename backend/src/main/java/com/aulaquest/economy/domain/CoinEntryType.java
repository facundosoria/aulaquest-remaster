package com.aulaquest.economy.domain;

/**
 * Los tipos de asiento del libro de monedas, con el signo que exige cada uno (también la base:
 * {@code economy_coin_entry_sign_check}).
 */
public enum CoinEntryType {
	MANUAL_GRANT_CREDIT(1),
	MANUAL_GRANT_DEBIT(-1),
	PURCHASE_DEBIT(-1),
	/** Anula otro asiento: el signo es el contrario del anulado. */
	REVERSAL(0),
	/** El premio en monedas de un desafío aprobado. */
	CHALLENGE_CREDIT(1);

	private final int sign;

	CoinEntryType(int sign) {
		this.sign = sign;
	}

	/** Si un monto de ese signo vale para este tipo. Una anulación vale con cualquiera. */
	public boolean admits(int amountSign) {
		return amountSign != 0 && (sign == 0 || sign == amountSign);
	}
}
