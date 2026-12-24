package com.aulaquest.market.domain.rules;

/** Por qué una oferta no se puede comprar: el {@code reason} del 409 {@code offer-unavailable}. */
public enum UnavailableReason {
	/** La cohorte no está activa (borrador o archivada). */
	COHORT_NOT_ACTIVE,
	/** El docente la desactivó. */
	INACTIVE,
	/** Pasó su vencimiento. */
	EXPIRED,
	/** No le queda stock. */
	SOLD_OUT,
	/** Su tipo no está en la lista de {@link SellableTypes}. */
	NO_EFFECT_YET
}
