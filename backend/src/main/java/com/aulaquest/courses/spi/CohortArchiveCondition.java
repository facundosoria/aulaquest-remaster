package com.aulaquest.courses.spi;

import java.util.Optional;
import java.util.UUID;

/**
 * Lo que otro módulo pide para que una cohorte se pueda archivar; lo implementa ese módulo con un
 * bean, y {@code courses} los llama a todos antes de archivar (por ejemplo, {@code challenges}: que no
 * quede un intento abierto).
 *
 * <p>Se llama con la cohorte bloqueada y con la organización en el hilo, dentro de la transacción del
 * archivo: no tiene que escribir nada.
 */
public interface CohortArchiveCondition {

	/**
	 * Vacío si no bloquea. Si bloquea, un código corto en mayúsculas (por ejemplo
	 * {@code OPEN_CHALLENGE_ATTEMPTS}): es el {@code reason} del 409 que recibe quien archiva.
	 */
	Optional<String> blockingReason(UUID cohortId);
}
