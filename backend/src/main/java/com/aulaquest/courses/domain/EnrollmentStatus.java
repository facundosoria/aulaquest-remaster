package com.aulaquest.courses.domain;

/** En qué quedó el pedido de un alumno para cursar. */
public enum EnrollmentStatus {
	/** Espera que un docente la apruebe o la rechace. Ocupa lugar. */
	PENDING,
	/** El alumno cursa. Ocupa lugar. */
	VALIDATED,
	/** Un docente la rechazó. No ocupa lugar, pero el alumno no se puede volver a inscribir. */
	REJECTED
}
