package com.aulaquest.courses.spi;

/** El papel de alguien que da una cohorte. Es por cohorte: no tiene que ver con el rol de la cuenta. */
public enum StaffRole {
	/** Maneja la cohorte, como un docente. */
	GESTOR,
	PROFESSOR,
	/** Ve la cohorte y sus inscripciones, pero no cambia nada. */
	PROFESSOR_READ_ONLY;

	/** Gestor y docente pueden cambiar la cohorte y resolver inscripciones; el de solo lectura, no. */
	public boolean canWrite() {
		return this != PROFESSOR_READ_ONLY;
	}
}
