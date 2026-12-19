package com.aulaquest.courses.domain.rules;

import java.time.LocalDate;
import java.util.Optional;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Cuándo y cuántos alumnos se pueden inscribir en una cohorte. Las tres reglas son opcionales:
 * {@code null} es que no aplica.
 *
 * @param opensOn el primer día en que se puede inscribir
 * @param closesOn el último día en que se puede inscribir (ese día todavía está abierto)
 * @param maxStudents lugares; los ocupan las inscripciones pendientes y las validadas
 */
public record EnrollmentRules(LocalDate opensOn, LocalDate closesOn, Integer maxStudents) {

	public static final EnrollmentRules NONE = new EnrollmentRules(null, null, null);

	/** Por qué un alumno no se puede inscribir. Es el {@code reason} del error {@code cohort-not-open}. */
	public enum Closed {
		/** La cohorte está en borrador o archivada. */
		NOT_ACTIVE,
		/** Hoy está fuera del período de inscripción. */
		CLOSED,
		/** No quedan lugares. */
		FULL
	}

	public EnrollmentRules {
		if (opensOn != null && closesOn != null && closesOn.isBefore(opensOn)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El cierre de la inscripción no puede ser anterior a su apertura.");
		}
		if (maxStudents != null && maxStudents < 1) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El máximo de alumnos tiene que ser 1 o más.");
		}
	}

	public boolean isOpenOn(LocalDate day) {
		return (opensOn == null || !day.isBefore(opensOn)) && (closesOn == null || !day.isAfter(closesOn));
	}

	/** @param occupied inscripciones que ocupan lugar: pendientes y validadas */
	public boolean isFull(long occupied) {
		return maxStudents != null && occupied >= maxStudents;
	}

	/**
	 * Si un alumno se puede inscribir hoy. Se mira en este orden: el estado, el período y el lugar.
	 *
	 * @return vacío si puede
	 */
	public Optional<Closed> check(boolean cohortActive, LocalDate today, long occupied) {
		if (!cohortActive) {
			return Optional.of(Closed.NOT_ACTIVE);
		}
		if (!isOpenOn(today)) {
			return Optional.of(Closed.CLOSED);
		}
		if (isFull(occupied)) {
			return Optional.of(Closed.FULL);
		}
		return Optional.empty();
	}
}
