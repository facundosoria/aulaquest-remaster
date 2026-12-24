package com.aulaquest.courses.spi;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Quiénes cursan una cohorte. Sin organización en el hilo lanza {@link IllegalStateException}.
 */
public interface CohortRoster {

	/**
	 * Los alumnos validados y sin retirar, en el orden en que se inscribieron. Una pendiente, rechazada
	 * o retirada no está. Una cohorte que no es de la organización del hilo da la lista vacía.
	 */
	List<RosterStudent> validatedStudents(UUID cohortId);

	/** Uno solo de {@link #validatedStudents}, sin leer a los demás; vacío si no está en esa lista. */
	default Optional<RosterStudent> validatedStudent(UUID cohortId, UUID accountId) {
		return validatedStudents(cohortId).stream().filter(student -> student.accountId().equals(accountId)).findFirst();
	}
}
