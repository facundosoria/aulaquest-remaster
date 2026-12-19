package com.aulaquest.economy.domain.rules;

/**
 * Cuántas vidas entran en una cuenta hasta el máximo de {@code PAR-12}. Al acreditar se corta en el
 * máximo, como el viejo ({@code acc/entity/accounts/StudentAccountEntity.java:272-276}); en una
 * compra entran todas o ninguna, como el control previo del mercado viejo
 * ({@code services/market/src/main/java/ar/edu/utn/frc/tup/p4/services/impl/PurchaseValidationServiceImpl.java:137-142}).
 */
public final class LivesCap {

	private LivesCap() {
	}

	/** Cuántas de las pedidas entran: entre 0 y las pedidas. */
	public static int fitting(int lives, int requested, int max) {
		if (requested <= 0) {
			throw new IllegalArgumentException("Las vidas a sumar son 1 o más: " + requested);
		}
		return Math.max(0, Math.min(requested, max - lives));
	}

	/** En una compra: si entran todas. */
	public static boolean purchaseFits(int lives, int requested, int max) {
		return fitting(lives, requested, max) == requested;
	}
}
