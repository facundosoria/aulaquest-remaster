package com.aulaquest.courses.spi;

/** En qué momento de su vida está una cohorte. Solo se avanza: borrador, activa, archivada. */
public enum CohortStatus {
	/** Recién creada: sin código de inscripción y sin alumnos. */
	DRAFT,
	/** Tiene código y acepta inscripciones. */
	ACTIVE,
	/** Cerrada: no se edita y su código quedó libre. */
	ARCHIVED
}
