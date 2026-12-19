package com.aulaquest.courses.spi;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Qué es una cuenta en una cohorte. El papel es por cohorte y no sale del rol de la cuenta: un
 * docente puede ser de solo lectura en una y docente en otra. Una cohorte dada de baja no cuenta.
 * Sin organización en el hilo lanza {@link IllegalStateException}.
 */
public interface CohortMemberships {

	/** El papel que tiene asignado en la cohorte, o vacío si no da esa cohorte. */
	Optional<StaffRole> staffRole(UUID cohortId, UUID accountId);

	/** Las cohortes en que tiene un papel, de cualquier estado. */
	Set<UUID> cohortsWhereStaff(UUID accountId);

	/** Si la cursa: tiene una inscripción validada y sin retirar. */
	boolean isValidatedStudent(UUID cohortId, UUID accountId);
}
