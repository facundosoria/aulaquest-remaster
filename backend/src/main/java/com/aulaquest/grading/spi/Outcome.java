package com.aulaquest.grading.spi;

/**
 * Cómo terminó la corrida de un trabajo {@code DONE}, como el viejo
 * ({@code services/sandbox/api/.../executions/domain/ExecutionStatus.java:6-24}): {@code COMPLETED} (corrió todo),
 * {@code TIMEOUT} y {@code MEMORY_LIMIT} (se cortó, con los puntos que llegó a juntar), más {@code REJECTED}: un
 * archivo que no se acepta, sin correr nada (por ejemplo, {@code SOURCE_TOO_LARGE}).
 */
public enum Outcome {
	COMPLETED, TIMEOUT, MEMORY_LIMIT, REJECTED
}
