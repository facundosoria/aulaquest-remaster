package com.aulaquest.platform.infrastructure.security;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * La sesión viaja en cookies, y el navegador las manda solas también cuando el pedido lo arma otro
 * sitio. Las cookies son {@code SameSite=Strict}; esta es la segunda barrera: un pedido que modifica
 * y dice venir de un origen que no es el del front se rechaza.
 *
 * <p>Un pedido sin {@code Origin} pasa: los navegadores lo mandan siempre en un pedido que modifica,
 * así que quien no lo manda no es un navegador y no tiene cookies ajenas que aprovechar.
 */
final class OriginPolicy {

	private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

	private final Set<String> allowedOrigins;

	OriginPolicy(Collection<String> allowedOrigins) {
		this.allowedOrigins = allowedOrigins.stream().map(OriginPolicy::normalize).collect(Collectors.toUnmodifiableSet());
	}

	boolean allows(String method, String origin) {
		if (SAFE_METHODS.contains(method.toUpperCase(Locale.ROOT))) {
			return true;
		}
		if (origin == null || origin.isBlank()) {
			return true;
		}
		return allowedOrigins.contains(normalize(origin));
	}

	private static String normalize(String origin) {
		String trimmed = origin.trim().toLowerCase(Locale.ROOT);
		return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
	}
}
