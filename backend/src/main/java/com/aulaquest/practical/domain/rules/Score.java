package com.aulaquest.practical.domain.rules;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.grading.spi.SuiteResult;

/**
 * La nota de una entrega, de 0 a 100 con dos decimales (spec, "Entrega, corrección y nota"; criterios 19 y 20).
 *
 * <p>Por cada suite del plan, la fracción obtenida (puntos obtenidos sobre máximos que informa el worker, entre 0 y 1)
 * por los puntos del plan; la suma, sobre el total de puntos del plan, por 100, redondeando la mitad hacia arriba. La
 * cuenta se hace con fracciones exactas y se redondea una sola vez, al final.
 *
 * <ul>
 *   <li>Se usan los puntos <b>del plan</b>, no los que informa el worker: el código del alumno corre junto al
 *       corredor y un resultado no puede inventar suites ni puntos. <i>Cambia:</i> el viejo confiaba en el total del
 *       worker ({@code services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/engine/kafka/SandboxResultAdapter.java:590-597}).</li>
 *   <li>Una suite del plan que no vino vale 0; una que vino y no está en el plan no cuenta.</li>
 *   <li>Una suite con más obtenidos que máximos cuenta como completa; con máximo 0, sin puntos o con obtenidos
 *       negativos, vale 0. <i>Cambia:</i> el viejo dejaba la corrida sin nota ({@code SandboxResultAdapter.java:591-596}).</li>
 *   <li>Una suite repetida en el resultado lo invalida: no hay nota, y quien llama lo trata como una falla de
 *       infraestructura.</li>
 *   <li>{@code TIMEOUT}, {@code MEMORY_LIMIT} y {@code REJECTED} dan 0 sin mirar las suites (el viejo, una corrida
 *       cortada sin puntos: {@code SandboxResultAdapter.java:459-462} y {@code :235-236}).</li>
 * </ul>
 */
public final class Score {

	public static final int SCALE = 2;

	private static final BigInteger HUNDRED = BigInteger.valueOf(100);

	private Score() {
	}

	/** @param earnedPoints lo que la suite suma, sobre {@code points}, con dos decimales */
	public record SuitePoints(String suiteId, int points, BigDecimal earnedPoints) {
	}

	/** @param suites una por suite del plan, en el orden del plan */
	public record Graded(BigDecimal score, List<SuitePoints> suites) {
	}

	/**
	 * La nota de un trabajo que terminó.
	 *
	 * @return vacío si el resultado no vale (una suite repetida)
	 */
	public static Optional<Graded> of(Outcome outcome, List<PlanSuite> plan, List<SuiteResult> results) {
		if (outcome != Outcome.COMPLETED) {
			return Optional.of(zero(plan));
		}
		Map<String, SuiteResult> byId = new HashMap<>();
		for (SuiteResult result : results) {
			if (byId.put(result.suiteId(), result) != null) {
				return Optional.empty();
			}
		}
		Fraction sum = Fraction.ZERO;
		long total = 0;
		List<SuitePoints> suites = new ArrayList<>(plan.size());
		for (PlanSuite suite : plan) {
			Fraction earned = fractionOf(byId.get(suite.id())).times(suite.points());
			suites.add(new SuitePoints(suite.id(), suite.points(), earned.rounded()));
			sum = sum.plus(earned);
			total += suite.points();
		}
		if (total <= 0) {
			throw new IllegalArgumentException("El plan no tiene puntos.");
		}
		BigDecimal score = sum.times(100).over(total).rounded();
		return Optional.of(new Graded(score, List.copyOf(suites)));
	}

	/** Cero en todo: lo que no corrió, se cortó o no se aceptó. */
	public static Graded zero(List<PlanSuite> plan) {
		BigDecimal nothing = BigDecimal.ZERO.setScale(SCALE);
		return new Graded(nothing, plan.stream().map(s -> new SuitePoints(s.id(), s.points(), nothing)).toList());
	}

	/** Obtenidos sobre máximos, entre 0 y 1. */
	private static Fraction fractionOf(SuiteResult result) {
		if (result == null || result.earned() == null || result.max() == null || result.max().signum() <= 0
				|| result.earned().signum() <= 0) {
			return Fraction.ZERO;
		}
		if (result.earned().compareTo(result.max()) >= 0) {
			return Fraction.ONE;
		}
		// Con la misma escala, el cociente de los dos enteros sin escala es el cociente de los dos números.
		int scale = Math.max(result.earned().scale(), result.max().scale());
		return new Fraction(result.earned().setScale(scale).unscaledValue(), result.max().setScale(scale).unscaledValue());
	}

	/** Una fracción exacta, con el denominador positivo. */
	private record Fraction(BigInteger numerator, BigInteger denominator) {

		static final Fraction ZERO = new Fraction(BigInteger.ZERO, BigInteger.ONE);
		static final Fraction ONE = new Fraction(BigInteger.ONE, BigInteger.ONE);

		Fraction {
			BigInteger common = numerator.gcd(denominator);
			if (common.signum() > 0) {
				numerator = numerator.divide(common);
				denominator = denominator.divide(common);
			}
		}

		Fraction plus(Fraction other) {
			return new Fraction(numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
					denominator.multiply(other.denominator));
		}

		Fraction times(long factor) {
			return new Fraction(numerator.multiply(BigInteger.valueOf(factor)), denominator);
		}

		Fraction over(long divisor) {
			return new Fraction(numerator, denominator.multiply(BigInteger.valueOf(divisor)));
		}

		BigDecimal rounded() {
			return new BigDecimal(numerator).divide(new BigDecimal(denominator), SCALE, RoundingMode.HALF_UP);
		}
	}
}
