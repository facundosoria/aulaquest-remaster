package com.aulaquest.economy.spi;

/** Cuándo se gasta un ítem que se usó en un desafío. */
public enum ConsumptionRule {
	ALWAYS_CONSUME,
	/** Solo si el desafío se aprueba. */
	CONSUME_ON_PASS_ONLY
}
