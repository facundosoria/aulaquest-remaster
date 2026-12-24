package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Las monedas y la XP de un intento. Se congelan al abrirlo con {@code PAR-01} y {@code PAR-03} de ese
 * momento ({@code ec/attempts/service/AttemptOpeningTransactions.java:1009}) y se pagan solo en la
 * primera aprobación ({@code ec/attempts/service/AttemptRewardEligibility.java:23-31}); desaprobado no
 * da nada ({@code ec/attempts/service/AttemptRewardRules.java:46-58}).
 *
 * <p>La XP es el núcleo del cálculo viejo ({@code ec/attempts/service/experience/ExperienceEngine.java:41-82}):
 * la máxima por la nota sobre 100, redondeada {@code HALF_UP} a entero, y con nota menor que 100 no
 * pasa de la máxima menos 1. Sin ajuste por IA, ítems, penalidad ni rachas ({@code PLAN.md} §11 n.º 142).
 */
public final class Rewards {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	private Rewards() {
	}

	/** Lo que paga un intento corregido. */
	public record Award(int coins, int xp) {

		public static final Award NONE = new Award(0, 0);
	}

	/** Las monedas del desafío o, si no tiene, las de {@code PAR-03} según sea obligatorio u optativo. */
	public static int coins(Integer challengeCoins, boolean mandatory, Map<?, ?> par03) {
		if (challengeCoins != null) {
			return challengeCoins;
		}
		return whole(par03.get(mandatory ? "mandatory" : "optional"), "PAR-03");
	}

	/** La XP máxima: la del desafío o la de {@code PAR-01} por dificultad. */
	public static int xpMax(Integer challengeXp, Difficulty difficulty, Map<?, ?> par01) {
		if (challengeXp != null) {
			return challengeXp;
		}
		return whole(par01.get(difficulty.xpKey()), "PAR-01");
	}

	/** La XP de una nota de 0 a 100 sobre una máxima. */
	public static int xp(int max, BigDecimal score) {
		BigDecimal clamped = score.max(BigDecimal.ZERO).min(HUNDRED);
		int scaled = BigDecimal.valueOf(max).multiply(clamped).divide(HUNDRED)
				.setScale(0, RoundingMode.HALF_UP).intValueExact();
		int cap = clamped.compareTo(HUNDRED) == 0 ? max : Math.max(0, max - 1);
		return Math.min(scaled, cap);
	}

	/**
	 * @param suppressed el desafío ya está aprobado en otro intento
	 * @param coins las que le corresponden ({@link PrizeDue})
	 * @param xpMax la congelada al abrir
	 */
	public static Award award(boolean passed, boolean suppressed, int coins, int xpMax, BigDecimal score) {
		if (!passed || suppressed) {
			return Award.NONE;
		}
		return new Award(coins, xp(xpMax, score));
	}

	private static int whole(Object value, String parameter) {
		if (!(value instanceof Number number)) {
			throw new IllegalStateException(parameter + " no trae el valor que hace falta: " + value);
		}
		return number.intValue();
	}
}
