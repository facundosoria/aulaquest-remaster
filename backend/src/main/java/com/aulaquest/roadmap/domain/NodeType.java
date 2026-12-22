package com.aulaquest.roadmap.domain;

/** De qué es un nodo. No cambia después de crearlo. */
public enum NodeType {
	/** Un texto y un enlace. No se aprueba: no puede ser requisito de una regla (lo marca leído {@code roadmap-lecturas}). */
	CONTENT,
	/** Un desafío de {@code challenges} de la misma cohorte. */
	CHALLENGE
}
