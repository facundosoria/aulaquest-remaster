package com.aulaquest.courses.spi;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Las cohortes de la organización del hilo, para otro módulo. Una cohorte dada de baja no existe para
 * nadie; una archivada sí, con su estado.
 *
 * <p>Sin organización en el hilo lanza {@link IllegalStateException}: sin ella el filtro no deja ver
 * nada, y devolver vacío escondería el error.
 */
public interface CohortDirectory {

	/** La cohorte, si es de la organización del hilo. */
	Optional<CohortSummary> find(UUID cohortId);

	/** Las activas de la organización, la que empieza antes primero. */
	List<CohortSummary> active();
}
