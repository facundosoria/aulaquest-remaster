package com.aulaquest.economy.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Montos de monedas: dos decimales, como el viejo ({@code acc-mig/V1__create_student_accounts.sql:10-11}),
 * y un saldo que va de 0 a 9.999.999.999,99 ({@code acc/services/impl/coins/CoinBalances.java:9}).
 */
public final class Coins {

	/** El saldo más alto que puede tener una cuenta: lo que entra en {@code numeric(12,2)}. */
	public static final BigDecimal MAX_BALANCE = new BigDecimal("9999999999.99");
	public static final int SCALE = 2;

	private Coins() {
	}

	/**
	 * Un monto que llega de afuera, ya con dos decimales. Ceros de más a la derecha no cuentan
	 * ({@code 1.500} es {@code 1.50}); un centavo partido sí ({@code 0.001} no pasa): nunca se redondea.
	 *
	 * @param cap el monto más alto que se acepta
	 * @throws ProblemException {@code validation-error} si falta, no es positivo, tiene más de dos
	 *     decimales o pasa el tope
	 */
	public static BigDecimal amount(BigDecimal value, BigDecimal cap) {
		if (value == null) {
			throw invalid("Falta el monto.");
		}
		if (value.signum() <= 0) {
			throw invalid("El monto tiene que ser mayor que 0.");
		}
		if (value.stripTrailingZeros().scale() > SCALE) {
			throw invalid("El monto tiene como mucho dos decimales.");
		}
		if (value.compareTo(cap) > 0) {
			throw invalid("El monto es como mucho " + cap.toPlainString() + ".");
		}
		return value.setScale(SCALE, RoundingMode.UNNECESSARY);
	}

	/** Si es un saldo posible: de 0 al máximo, con dos decimales como mucho. */
	public static boolean isBalance(BigDecimal balance) {
		return balance != null && balance.signum() >= 0 && balance.compareTo(MAX_BALANCE) <= 0
				&& balance.stripTrailingZeros().scale() <= SCALE;
	}

	/** Cuánto entra todavía en una cuenta con ese saldo antes de llegar al máximo. */
	public static BigDecimal room(BigDecimal balance) {
		return MAX_BALANCE.subtract(balance).setScale(SCALE, RoundingMode.UNNECESSARY);
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
