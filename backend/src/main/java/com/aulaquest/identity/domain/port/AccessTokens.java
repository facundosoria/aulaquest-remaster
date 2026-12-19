package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** El token de acceso: firmado, de vida corta, y solo dice a qué sesión pertenece. */
public interface AccessTokens {

	String issue(Claims claims);

	/** Vacío si el token no es nuestro, fue alterado o venció. */
	Optional<Claims> verify(String token, Instant now);

	record Claims(UUID accountId, UUID organizationId, UUID sessionId, Instant expiresAt) {
	}
}
