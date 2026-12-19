package com.aulaquest.courses.domain;

/** La condición con la que un alumno termina la cohorte. */
public enum FinalStatus {
	PROMOTED,
	REGULAR,
	/** Libre. */
	NOT_REGULAR,
	/** Abandonó. */
	DROPPED_OUT
}
