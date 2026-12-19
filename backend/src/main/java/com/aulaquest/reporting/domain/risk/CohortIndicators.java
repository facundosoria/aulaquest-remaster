package com.aulaquest.reporting.domain.risk;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Los números de una cohorte, sobre los alumnos del panel: la tasa de aprobación, cuántos hay en cada
 * nivel y los cuatro indicadores de las alertas. Todo va en porcentaje o en días con dos decimales,
 * redondeado a la mitad hacia arriba, como el sistema viejo ({@code TeacherPanelAggregates.java} y
 * {@code AlertMetricCalculatorImpl.java}).
 */
public final class CohortIndicators {

	private static final int SCALE = 2;
	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);

	private CohortIndicators() {
	}

	/** Aprobados sobre resueltos de la cohorte; vacía si nadie resolvió un desafío. */
	public static Optional<BigDecimal> approvalRate(List<StudentProgress> students) {
		long passed = students.stream().mapToLong(StudentProgress::challengesPassed).sum();
		long settled = students.stream().mapToLong(StudentProgress::settled).sum();
		return settled == 0 ? Optional.empty() : Optional.of(percent(passed, settled));
	}

	/** Cuántos alumnos hay en cada nivel; están los tres aunque alguno sea cero. */
	public static Map<RiskLevel, Integer> distribution(List<RiskAssessment> assessments) {
		Map<RiskLevel, Integer> distribution = new EnumMap<>(RiskLevel.class);
		for (RiskLevel level : RiskLevel.values()) {
			distribution.put(level, 0);
		}
		assessments.forEach(assessment -> distribution.merge(assessment.level(), 1, Integer::sum));
		return distribution;
	}

	/**
	 * El valor de un indicador.
	 *
	 * @return vacío si la cohorte no tiene alumnos: una cohorte vacía no se evalúa
	 */
	public static Optional<BigDecimal> measure(Indicator indicator, List<StudentProgress> students, Instant now) {
		if (students.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(switch (indicator) {
			case FAILURE_RATE -> failureRate(students);
			case INACTIVITY_DAYS -> inactivityDays(students, now);
			case HIGH_RISK_STUDENTS_RATE -> percent(students.stream()
					.filter(student -> RiskClassifier.classify(student, now).level() == RiskLevel.RED).count(),
					students.size());
			case DROPOUT_RATE -> percent(students.stream().filter(student -> student.attempts() == 0).count(),
					students.size());
		});
	}

	/** Fallados sobre resueltos de toda la cohorte; sin resueltos, 0. */
	private static BigDecimal failureRate(List<StudentProgress> students) {
		long failed = students.stream().mapToLong(StudentProgress::challengesFailed).sum();
		long settled = students.stream().mapToLong(StudentProgress::settled).sum();
		return settled == 0 ? ZERO : percent(failed, settled);
	}

	/** Los días enteros desde la última actividad, el mayor entre los que tuvieron alguna; si nadie, 0. */
	private static BigDecimal inactivityDays(List<StudentProgress> students, Instant now) {
		long days = students.stream().filter(student -> student.lastActivityAt() != null)
				.mapToLong(student -> RiskClassifier.inactivity(student, now).toDays()).max().orElse(0);
		return BigDecimal.valueOf(days).setScale(SCALE);
	}

	private static BigDecimal percent(long part, long whole) {
		return BigDecimal.valueOf(part).multiply(HUNDRED).divide(BigDecimal.valueOf(whole), SCALE, RoundingMode.HALF_UP);
	}
}
