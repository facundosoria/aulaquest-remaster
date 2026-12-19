package com.aulaquest.administration.domain.rules;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Los números que deja JSON, comparados sin pasar por {@code double}. */
final class Numbers {

	private static final BigDecimal MIN_LONG = BigDecimal.valueOf(Long.MIN_VALUE);
	private static final BigDecimal MAX_LONG = BigDecimal.valueOf(Long.MAX_VALUE);

	private Numbers() {
	}

	/** El número exacto, o {@code null} si no es finito ({@code NaN}, infinito). */
	static BigDecimal decimalOf(Number number) {
		return switch (number) {
			case BigDecimal decimal -> decimal;
			case BigInteger integer -> new BigDecimal(integer);
			case Double real -> real.isNaN() || real.isInfinite() ? null : new BigDecimal(real.toString());
			case Float real -> real.isNaN() || real.isInfinite() ? null : new BigDecimal(real.toString());
			default -> BigDecimal.valueOf(number.longValue());
		};
	}

	static boolean isWhole(BigDecimal decimal) {
		return decimal.signum() == 0 || decimal.stripTrailingZeros().scale() <= 0;
	}

	static boolean fitsLong(BigDecimal decimal) {
		return decimal.compareTo(MIN_LONG) >= 0 && decimal.compareTo(MAX_LONG) <= 0;
	}
}
