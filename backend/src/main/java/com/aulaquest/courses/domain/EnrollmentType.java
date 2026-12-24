package com.aulaquest.courses.domain;

/** Cómo llegó el alumno a la cohorte. */
public enum EnrollmentType {
	/** Se inscribió con el código. */
	INVITATION_CODE,
	/** Se inscribió con el código y un docente la aprobó a mano. */
	MANUAL_TEACHER,
	/** Figuraba en la lista de la cohorte: quedó validado al confirmar. */
	ROSTER
}
