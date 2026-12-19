package com.aulaquest.identity.application;

import java.time.Instant;

import com.aulaquest.platform.spi.security.AuthenticatedUser;

/** El usuario que un token de acceso válido identifica, y hasta cuándo sirve ese token. */
public record VerifiedAccess(AuthenticatedUser user, Instant accessExpiresAt) {
}
