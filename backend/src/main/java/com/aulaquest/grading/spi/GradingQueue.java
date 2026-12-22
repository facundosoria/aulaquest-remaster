package com.aulaquest.grading.spi;

/** Encolar un pedido de corrección. */
public interface GradingQueue {

	/**
	 * Encola el pedido en la organización del hilo, <b>dentro de la transacción de quien encola</b>
	 * ({@code MANDATORY}): si esa transacción se deshace, no queda trabajo. Toma el candado de la cola hasta el final
	 * de esa transacción, así que conviene encolar al final y no hacer nada lento después.
	 *
	 * @return el trabajo; con la misma clave y los mismos datos, el que ya estaba, con {@code repeated}
	 * @throws IllegalArgumentException un pedido que no cumple los topes, o un {@code requester} sin
	 *         {@link GradingSources}: es un error de programación de quien encola
	 * @throws IllegalStateException sin organización en el hilo
	 * @throws org.springframework.transaction.IllegalTransactionStateException fuera de una transacción
	 * @throws com.aulaquest.platform.spi.error.ProblemException {@code grading-request-mismatch} (409) con la misma
	 *         clave y otros datos; {@code grading-busy} (429) si el alumno ya tiene 3 trabajos sin terminar;
	 *         {@code grading-queue-full} (429) con 100 trabajos esperando en la instalación. Los dos 429 llevan
	 *         {@code retryAfterSeconds}
	 */
	GradingTicket submit(GradingRequest request);
}
