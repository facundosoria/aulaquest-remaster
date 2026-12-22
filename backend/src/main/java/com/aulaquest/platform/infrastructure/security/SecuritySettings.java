package com.aulaquest.platform.infrastructure.security;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * @param allowedOrigins orígenes del front (esquema, host y puerto) desde los que un navegador puede
 *     hacer pedidos que modifican
 * @param rateLimit tope de pedidos por IP sobre {@code /api/v1/auth/**}
 * @param maxBodySize tope del cuerpo de un pedido; las rutas con tope propio están en {@code BodyLimitFilter}
 */
@ConfigurationProperties("aulaquest.security")
public record SecuritySettings(List<String> allowedOrigins, RateLimit rateLimit, DataSize maxBodySize) {

	public SecuritySettings {
		allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
		rateLimit = rateLimit == null ? new RateLimit(null, null, null, null) : rateLimit;
		maxBodySize = maxBodySize == null ? DataSize.ofMegabytes(2) : maxBodySize;
	}

	/**
	 * @param requests cuántos pedidos por {@code window} se aceptan de una IP (en IPv6, de un /64). De
	 *     fábrica 600 por minuto: una escuela entera puede salir por una sola IP
	 * @param window en cuánto tiempo se reponen
	 * @param maxAddresses cuántas IP se recuerdan a la vez
	 * @param trustedProxies IP o rangos CIDR de los proxies a los que se les cree {@code X-Forwarded-For}.
	 *     Vacío: no se le cree a ninguno
	 */
	public record RateLimit(Integer requests, Duration window, Integer maxAddresses, List<String> trustedProxies) {

		public RateLimit {
			requests = requests == null ? 600 : requests;
			window = window == null ? Duration.ofMinutes(1) : window;
			maxAddresses = maxAddresses == null ? 20_000 : maxAddresses;
			trustedProxies = trustedProxies == null ? List.of() : List.copyOf(trustedProxies);
		}
	}
}
