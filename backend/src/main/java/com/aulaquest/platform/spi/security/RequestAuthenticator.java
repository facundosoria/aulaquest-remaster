package com.aulaquest.platform.spi.security;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Reconoce al usuario de un pedido. {@code platform} arma la cadena de seguridad y le pregunta a
 * quien implemente esto ({@code identity}); así {@code platform} no depende de ningún módulo.
 */
public interface RequestAuthenticator {

	/** Vacío si el pedido no trae una sesión válida. Nunca lanza por una credencial inválida. */
	Optional<AuthenticatedUser> authenticate(HttpServletRequest request);
}
