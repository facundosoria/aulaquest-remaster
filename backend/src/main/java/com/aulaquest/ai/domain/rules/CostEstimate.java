package com.aulaquest.ai.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * El costo estimado en dólares: tokens por la tarifa de 1.000, con seis decimales y redondeado hacia arriba (la
 * tarifa es una cota: el costo anotado nunca queda por debajo de ella).
 */
public final class CostEstimate {

	private CostEstimate() {
	}

	public static BigDecimal of(long tokens, BigDecimal usdPer1kTokens) {
		Objects.requireNonNull(usdPer1kTokens, "Falta la tarifa");
		if (tokens < 0 || usdPer1kTokens.signum() < 0) {
			throw new IllegalArgumentException("Los tokens y la tarifa no son negativos");
		}
		return usdPer1kTokens.multiply(BigDecimal.valueOf(tokens)).movePointLeft(3).setScale(6, RoundingMode.CEILING);
	}
}
