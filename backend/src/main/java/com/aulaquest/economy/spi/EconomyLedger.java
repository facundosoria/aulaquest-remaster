package com.aulaquest.economy.spi;

/**
 * Lo que otro módulo mueve en una cuenta. Corre en la transacción de quien llama
 * ({@code Propagation.MANDATORY}): si su operación se deshace, el movimiento también, y no se publica
 * ningún evento. Fuera de una transacción lanza {@code IllegalTransactionStateException}.
 *
 * <p>Antes de mover, asegura la cuenta: si no existe, o está cerrada por retiro, y {@code courses}
 * dice que el alumno cursa, la abre o la reabre en una transacción propia, que queda aunque la de
 * quien llama se deshaga.
 *
 * @see com.aulaquest.economy.spi
 */
public interface EconomyLedger {

	/**
	 * Cobra. Lanza {@code ProblemException} {@code insufficient-funds} si el saldo no alcanza,
	 * {@code account-closed} si la cuenta está cerrada, {@code not-found} si el alumno no tiene cuenta
	 * ni cursa la cohorte, y {@code conflict} si la referencia ya se cobró con otro monto.
	 */
	CoinReceipt charge(Charge charge);

	/** Acredita vidas compradas. {@code life-cap-reached} si no entran todas; las demás, como {@link #charge}. */
	LivesReceipt creditPurchasedLives(LivesPurchase purchase);

	/** Entrega un ítem, disponible. {@code account-closed} y {@code not-found} como {@link #charge}. */
	ItemReceipt deliverItem(ItemDelivery delivery);
}
