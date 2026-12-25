package com.aulaquest.courses.spi;

/** La condición con la que un alumno termina la cohorte, como la ve otro módulo. */
public enum StudentFinalStatus {
	PROMOTED,
	REGULAR,
	/** Libre. */
	NOT_REGULAR,
	/** Abandonó. */
	DROPPED_OUT
}
