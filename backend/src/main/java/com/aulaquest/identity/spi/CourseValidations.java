package com.aulaquest.identity.spi;

import java.util.UUID;

/** Lo que {@code identity} hace cuando otro módulo valida que un alumno está en un curso. */
public interface CourseValidations {

	/**
	 * Pasa la cuenta de {@code PENDING_COURSE} a {@code ACTIVE}. Con cualquier otro estado, otro rol o una cuenta que
	 * no existe en la organización del hilo no cambia nada y no falla. Bloquea la fila de la cuenta hasta el final de
	 * la transacción de quien llama, así que se llama con los bloqueos propios ya tomados.
	 *
	 * @throws org.springframework.transaction.IllegalTransactionStateException sin transacción abierta: la
	 *     validación y la activación quedan las dos o ninguna
	 */
	void studentValidated(UUID accountId);
}
