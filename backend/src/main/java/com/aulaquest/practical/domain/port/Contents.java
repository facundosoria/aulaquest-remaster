package com.aulaquest.practical.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.PracticalContent;

/** El contenido práctico de la organización del hilo. Se cambia con la fila bloqueada ({@link RowLocks}). */
public interface Contents {

	PracticalContent saveAndFlush(PracticalContent content);

	Optional<PracticalContent> findByChallengeId(UUID challengeId);

	/** Si la organización ya tiene contenido: entonces no puede conectar otra cuenta de GitHub. */
	boolean existsByIdNotNull();
}
