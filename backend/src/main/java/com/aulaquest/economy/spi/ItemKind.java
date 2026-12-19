package com.aulaquest.economy.spi;

/**
 * Qué es un ítem del inventario. Son los tipos del mercado viejo menos la vida, que no es ítem: suma
 * vidas ({@code services/market/src/main/resources/db/migration/V1__baseline.sql:35-36}).
 */
public enum ItemKind {
	/** Evita perder una vida al desaprobar. */
	SHIELD("ABSORB_FAILURE"),
	/** Multiplica la XP de un desafío. */
	BOOST_XP("BOOST_XP"),
	/** Multiplica las monedas de un desafío. */
	BOOST_COINS("BOOST_COINS");

	private final String effect;

	ItemKind(String effect) {
		this.effect = effect;
	}

	/**
	 * El código de efecto que el viejo guardaba con el ítem
	 * ({@code services/market/src/main/java/ar/edu/utn/frc/tup/p4/dtos/events/ItemConfirmedPayloadDto.java:112-115}).
	 */
	public String effect() {
		return effect;
	}
}
