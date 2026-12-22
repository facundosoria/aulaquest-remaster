package com.aulaquest.roadmap.spi;

/**
 * Acreditar XP a un alumno desde otro módulo (los cofres de {@code market}). Suma al nivel y no a las reglas del camino.
 *
 * <p>Corre en la transacción de quien llama ({@code Propagation.MANDATORY}): sin transacción lanza
 * {@code IllegalTransactionStateException}. Es idempotente por referencia: la misma referencia con los mismos datos
 * devuelve el crédito que hay con {@code repeated}, sin sumar otra vez; con otra XP, otro alumno u otra cohorte, 409
 * {@code xp-credit-mismatch}.
 *
 * <p><b>Quien llama tiene bloqueada su referencia</b> (la orden de {@code market}): dos créditos de la misma referencia
 * no llegan a la vez. El único {@code (organization_id, source, reference_id)} queda de respaldo: si dos llegaran a la
 * vez igual, el segundo espera al primero y choca contra el único, su transacción se deshace (500, un error de quien
 * llama) y la XP no se suma dos veces.
 */
public interface XpCredits {

	/**
	 * @throws IllegalStateException sin organización en el hilo
	 * @throws IllegalArgumentException con XP fuera de 1 a 1.000.000 o un dato nulo: es un error de quien llama
	 * @throws com.aulaquest.platform.spi.error.ProblemException {@code not-found} si la cohorte no es de la
	 *     organización; {@code student-not-enrolled} si el alumno no la cursa; {@code xp-credit-mismatch}
	 */
	XpReceipt credit(XpCredit credit);
}
