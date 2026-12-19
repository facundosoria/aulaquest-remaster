package com.aulaquest.platform.infrastructure.security;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param allowedOrigins orígenes del front (esquema, host y puerto) desde los que un navegador puede
 *     hacer pedidos que modifican
 */
@ConfigurationProperties("aulaquest.security")
public record SecuritySettings(List<String> allowedOrigins) {

	public SecuritySettings {
		allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
	}
}
