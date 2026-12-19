package com.aulaquest.economy.spi;

import java.util.Optional;
import java.util.UUID;

/** Las cuentas de {@code economy}, para leer. No asegura ni abre nada. */
public interface EconomyAccounts {

	/**
	 * La cuenta del alumno en la cohorte, de la organización del hilo; vacío si no tiene, o si la
	 * cohorte es de otra organización.
	 *
	 * @throws IllegalStateException sin organización en el hilo
	 */
	Optional<AccountView> find(UUID cohortId, UUID studentId);
}
