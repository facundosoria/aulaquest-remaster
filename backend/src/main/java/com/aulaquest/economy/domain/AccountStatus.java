package com.aulaquest.economy.domain;

/** En qué está una cuenta. Solo la abierta admite movimientos; las otras dos se siguen viendo. */
public enum AccountStatus {
	OPEN,
	/** Retiraron al alumno: si vuelve a quedar validado, la misma cuenta se reabre. */
	UNENROLLED,
	/** La cohorte se archivó: cerrada para siempre. */
	ARCHIVED
}
