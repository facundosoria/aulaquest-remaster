package com.aulaquest.roadmap.spi;

import java.util.UUID;

/**
 * La XP y el nivel de un alumno en una cohorte, para otro módulo. De la organización del hilo; lee lo que hay en la
 * base, sin copias.
 */
public interface StudentProgress {

	/**
	 * @throws IllegalStateException sin organización en el hilo
	 * @throws com.aulaquest.platform.spi.error.ProblemException {@code not-found} si la cohorte no es de la organización
	 */
	ProgressView of(UUID cohortId, UUID studentId);
}
