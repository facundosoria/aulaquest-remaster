package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.RefreshToken;

public interface RefreshTokens {

	RefreshToken save(RefreshToken token);

	Optional<RefreshToken> findByTokenHash(String tokenHash);

	/** Marca el primer uso. Si ya estaba usado no cambia nada: la fecha del primer uso es la que vale. */
	int markUsed(UUID id, Instant now);

	/**
	 * Borra los tokens de la sesión creados antes de {@code limit}. Los usados se guardan mientras
	 * podrían volver a presentarse, porque así se detecta una copia robada.
	 */
	int deleteCreatedBefore(UUID sessionId, Instant limit);
}
