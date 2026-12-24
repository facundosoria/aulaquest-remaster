package com.aulaquest.courses.domain;

/** En qué está una fila de la lista de una cohorte. */
public enum RosterStatus {
	NOT_INVITED,
	QUEUED,
	INVITED,
	CANNOT_INVITE,
	ENROLLED,
	/** Solo para mostrar, nunca se guarda: una {@link #INVITED} cuya cuenta ya se activó. */
	ACTIVATED
}
