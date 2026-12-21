package com.aulaquest.chat.domain.rules;

/** Por qué una sala que se lee no se escribe. */
public enum ReadOnlyReason {
	/** La cohorte de la sala está archivada. */
	COHORT_ARCHIVED,
	/** Las dos cuentas de un directo ya no comparten una cohorte activa. */
	NO_SHARED_ACTIVE_COHORT,
	/** Una de las dos cuentas de un directo bloqueó a la otra. */
	BLOCKED
}
