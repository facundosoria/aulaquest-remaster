package com.aulaquest.courses.spi;

import java.util.List;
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
}
