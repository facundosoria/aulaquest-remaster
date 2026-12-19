package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Session;

public interface Sessions {

	Session save(Session session);

	Optional<Session> findById(UUID id);

	/** Corre el vencimiento de una sesión abierta. */
	int renew(UUID id, Instant now, Instant expiresAt);

	/** Cierra la sesión. Si ya estaba cerrada no cambia nada. */
	int revoke(UUID id, Instant now, String reason);

	/** Cierra todas las sesiones abiertas de una cuenta. */
	int revokeAllOf(UUID accountId, Instant now, String reason);

	/** Borra las que vencieron, con sus tokens de renovación. */
	int deleteExpiredBefore(Instant now);
}
