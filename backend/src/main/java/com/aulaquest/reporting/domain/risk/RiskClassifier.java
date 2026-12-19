package com.aulaquest.reporting.domain.risk;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * El riesgo de un alumno. Es la regla del sistema viejo
 * ({@code services/backoffice/.../reporting/services/risk/AcademicRiskClassifier.java}) con sus
 * valores por defecto ({@code RiskProperties.java}) como constantes, y se calcula al leer, con la hora
 * que se le pasa.
 *
 * <p>Se mira primero el rojo, después el amarillo y al final el verde. Las tasas son sobre los
 * desafíos resueltos y solo cuentan con 3 o más. Se comparan en enteros ({@code fallados * 100}
 * contra {@code 60 * resueltos}), sin redondeos.
 */
public final class RiskClassifier {

	/** Más que esto sin actividad es rojo. */
	public static final Duration RED_INACTIVITY = Duration.ofDays(10);
	/** Desde esto (y hasta el rojo) sin actividad es amarillo. */
	public static final Duration YELLOW_INACTIVITY = Duration.ofDays(5);
	/** Más de este porcentaje de fallados es rojo. */
	public static final int RED_FAILURE_RATE = 60;
	/** Desde este porcentaje de fallados (y hasta el rojo) es amarillo. */
	public static final int YELLOW_FAILURE_RATE = 40;
	/** Desde este porcentaje de aprobados es verde. */
	public static final int GREEN_APPROVAL_RATE = 70;
	/** Desafíos resueltos que hacen falta para mirar las tasas. */
	public static final int MIN_SETTLED = 3;
	/** Agotar las vidas no cuenta todavía, como en el sistema viejo ({@code livesExhaustedEnabled}). */
	static final boolean LIVES_EXHAUSTED_COUNTS = false;

	private RiskClassifier() {
	}

	public static RiskAssessment classify(StudentProgress student, Instant now) {
		return classify(student, now, LIVES_EXHAUSTED_COUNTS);
	}

	/** @param livesExhaustedCounts si agotar las vidas da rojo; afuera siempre es {@link #LIVES_EXHAUSTED_COUNTS} */
	static RiskAssessment classify(StudentProgress student, Instant now, boolean livesExhaustedCounts) {
		Duration inactivity = inactivity(student, now);
		int settled = student.settled();
		boolean sample = settled >= MIN_SETTLED;
		long failedPercent = 100L * student.challengesFailed();
		long passedPercent = 100L * student.challengesPassed();

		List<RiskFactor> red = new ArrayList<>();
		if (inactivity.compareTo(RED_INACTIVITY) > 0) {
			red.add(RiskFactor.INACTIVITY_GT_10_DAYS);
		}
		if (sample && failedPercent > (long) RED_FAILURE_RATE * settled) {
			red.add(RiskFactor.FAILURE_RATE_GT_60);
		}
		if (livesExhaustedCounts && student.livesExhausted() > 0) {
			red.add(RiskFactor.LIVES_EXHAUSTED);
		}
		if (!red.isEmpty()) {
			return new RiskAssessment(RiskLevel.RED, red);
		}

		List<RiskFactor> yellow = new ArrayList<>();
		if (inactivity.compareTo(YELLOW_INACTIVITY) >= 0) {
			yellow.add(RiskFactor.INACTIVITY_5_TO_10_DAYS);
		}
		if (sample && failedPercent >= (long) YELLOW_FAILURE_RATE * settled) {
			yellow.add(RiskFactor.FAILURE_RATE_40_TO_60);
		}
		if (!yellow.isEmpty()) {
			if (!sample) {
				yellow.add(RiskFactor.INSUFFICIENT_SAMPLE);
			}
			return new RiskAssessment(RiskLevel.YELLOW, yellow);
		}

		if (!sample) {
			return new RiskAssessment(RiskLevel.GREEN, List.of(RiskFactor.INSUFFICIENT_SAMPLE));
		}
		if (passedPercent >= (long) GREEN_APPROVAL_RATE * settled) {
			return new RiskAssessment(RiskLevel.GREEN, List.of(RiskFactor.APPROVAL_RATE_GE_70));
		}
		return new RiskAssessment(RiskLevel.YELLOW, List.of(RiskFactor.MODERATE_PERFORMANCE_GAP));
	}

	/**
	 * Cuánto hace que no hace nada: desde la última actividad o, si no tuvo, desde la inscripción. Una
	 * fecha futura (relojes corridos) cuenta como cero.
	 */
	public static Duration inactivity(StudentProgress student, Instant now) {
		Instant since = student.lastActivityAt() != null ? student.lastActivityAt() : student.enrolledAt();
		Duration inactivity = Duration.between(since, now);
		return inactivity.isNegative() ? Duration.ZERO : inactivity;
	}
}
