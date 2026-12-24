package com.aulaquest.practical.domain;

/** En qué está una prueba de la solución. De {@code QUEUED} se sale una sola vez: las demás son finales. */
public enum ReferenceRunStatus {
	QUEUED, PASSED, NOT_PASSED, FAILED,
	/** El contenido cambió antes de que terminara: no se mira. */
	SUPERSEDED
}
