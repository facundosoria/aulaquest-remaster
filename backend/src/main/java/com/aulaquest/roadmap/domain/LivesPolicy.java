package com.aulaquest.roadmap.domain;

/**
 * Cómo trata las vidas un nodo de desafío ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/entities/NodeEntity.java:83-86}).
 * <i>Cambia</i>: sale {@code LLM}, que vuelve con {@code ai}.
 */
public enum LivesPolicy {
	/** Como cualquier desafío. */
	STANDARD,
	/** Se abre solo con cero vidas (contando las que están en juego) y aprobarlo devuelve una vida, sin monedas ni XP. */
	RECOVERY
}
