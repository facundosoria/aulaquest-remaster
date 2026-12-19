package com.aulaquest.challenges.spi;

/** Cuándo ve el alumno la corrección completa de un intento corregido. */
public enum CorrectionRelease {
	/** Si ese intento aprobó. */
	ON_PASS,
	/** Cuando pasó el vencimiento del desafío; sin vencimiento, nunca. */
	AFTER_DUE_DATE,
	NEVER
}
