package com.aulaquest.challenges.spi;

import java.util.UUID;

/**
 * El intento abierto, bloqueado para que el contenido escriba en él. Corre en la transacción de quien
 * llama ({@code MANDATORY}), que tiene que poder escribir.
 */
public interface AttemptLocks {

	/**
	 * Bloquea el intento hasta el final de la transacción de quien llama y lo relee de la base.
	 * {@code not-found} si no existe o no es de ese alumno; {@code attempt-closed} si no está abierto,
	 * si ya pasó su hora, aunque la tarea todavía no lo haya cerrado, o si está en corrección (se entregó o venció
	 * y el contenido todavía no tiene la nota), antes y después de su hora.
	 */
	OpenAttempt lockOpen(UUID attemptId, UUID studentId);
}
