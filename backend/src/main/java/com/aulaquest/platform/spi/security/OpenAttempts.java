package com.aulaquest.platform.spi.security;

import java.util.UUID;

/** Lo implementa quien tiene los intentos, como {@link RequestAuthenticator} lo implementa {@code identity}. */
public interface OpenAttempts {

	/**
	 * Si el intento es de esa cuenta, está abierto, no venció y no está en corrección. En la organización del hilo.
	 * Ante cualquier duda, {@code false}.
	 */
	boolean isOwnOpen(UUID accountId, UUID attemptId);
}
