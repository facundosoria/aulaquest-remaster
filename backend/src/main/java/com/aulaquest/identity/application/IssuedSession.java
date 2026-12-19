package com.aulaquest.identity.application;

import java.time.Instant;

/** Una sesión recién abierta o renovada, con los dos tokens en claro para mandarlos al navegador. */
public record IssuedSession(SessionView session, String accessToken, Instant accessExpiresAt, String refreshToken) {
}
