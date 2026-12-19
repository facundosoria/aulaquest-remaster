package com.aulaquest.challenges.spi;

import java.util.Optional;
import java.util.UUID;

/** Los intentos de la organización del hilo, para leer. */
public interface AttemptDirectory {

	Optional<AttemptView> find(UUID attemptId);

	/**
	 * Si el alumno ya puede ver la corrección completa de ese intento, según el desafío: falso si no está
	 * corregido; con {@code ON_PASS}, si ese intento aprobó; con {@code AFTER_DUE_DATE}, si el desafío
	 * tiene vencimiento y ya pasó; con {@code NEVER}, nunca. Falso si el intento no existe.
	 */
	boolean correctionVisible(UUID attemptId);
}
