package com.aulaquest.community.domain;

/** Por qué se reporta algo. Sale {@code DUPLICATE} del viejo: no hay duplicados en el núcleo. */
public enum ReportReason {
	SPAM,
	OFFENSIVE,
	INAPPROPRIATE,
	/** Pide una descripción. */
	OTHER
}
