package com.aulaquest.economy.domain;

import java.util.Set;

/**
 * Quién le pide al libro un movimiento, con la lista de lo que cada uno puede escribir: nada se
 * concede por no estar prohibido ({@code AGENTS.md}, "Cómo se trabaja" n.º 7). {@code application.Ledger}
 * rechaza un tipo de asiento que no está en la lista de quien lo pide.
 */
public enum LedgerSource {
	/** Abrir una cuenta: las vidas iniciales. */
	ACCOUNTS(Set.of(), Set.of(LifeEntryType.INITIAL_CREDIT)),
	/** El ajuste manual del docente y su anulación. */
	GRANTS(Set.of(CoinEntryType.MANUAL_GRANT_CREDIT, CoinEntryType.MANUAL_GRANT_DEBIT, CoinEntryType.REVERSAL), Set.of()),
	/** Otro módulo que cobra o acredita vidas compradas ({@code EconomyLedger}). */
	MARKET(Set.of(CoinEntryType.PURCHASE_DEBIT), Set.of(LifeEntryType.PURCHASE_CREDIT)),
	/** {@code challenges}: el premio y la vida que se pierde ({@code ChallengeStakes}). */
	CHALLENGES(Set.of(CoinEntryType.CHALLENGE_CREDIT, CoinEntryType.CHALLENGE_ADJUST_CREDIT,
			CoinEntryType.CHALLENGE_ADJUST_DEBIT), Set.of(LifeEntryType.CHALLENGE_DEBIT, LifeEntryType.CHALLENGE_ADJUST_CREDIT,
			LifeEntryType.CHALLENGE_ADJUST_DEBIT)),
	/**
	 * {@code challenges}: la vida que devuelve aprobar un intento de recuperación. Solo la usa
	 * {@code ChallengeStakes.recoverLife}: ningún otro método escribe {@code RECOVERY_CREDIT}.
	 */
	RECOVERY(Set.of(), Set.of(LifeEntryType.RECOVERY_CREDIT));

	private final Set<CoinEntryType> coinTypes;
	private final Set<LifeEntryType> lifeTypes;

	LedgerSource(Set<CoinEntryType> coinTypes, Set<LifeEntryType> lifeTypes) {
		this.coinTypes = coinTypes;
		this.lifeTypes = lifeTypes;
	}

	public boolean allows(CoinEntryType type) {
		return coinTypes.contains(type);
	}

	public boolean allows(LifeEntryType type) {
		return lifeTypes.contains(type);
	}
}
