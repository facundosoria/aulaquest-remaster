package com.aulaquest.identity.spi;

import java.util.Optional;
import java.util.UUID;

/**
 * Lo que otro módulo tiene atado al rol de una cuenta. Lo implementa quien lo sabe: {@code identity} no puede
 * preguntarle por su {@code spi} sin hacer un ciclo. Se llama con la cuenta tomada y en la transacción del cambio, así
 * que la implementación solo lee, sin bloquear filas.
 */
public interface RoleCommitments {

	/** @return por qué el rol de esa cuenta no puede cambiar, o vacío */
	Optional<String> holdingRoleOf(UUID accountId);
}
