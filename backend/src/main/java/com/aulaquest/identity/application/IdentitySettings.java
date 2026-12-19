package com.aulaquest.identity.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param frontUrl dirección del front, sin barra final: con ella se arman los enlaces de los correos
 * @param accessTtl cuánto dura el token de acceso
 * @param refreshTtl cuánto dura una sesión sin renovarse
 * @param refreshReuseGrace cuánto tiempo se acepta de nuevo un token de renovación ya usado (dos
 *     pestañas que renuevan a la vez)
 * @param bcryptStrength costo de BCrypt; solo los tests lo bajan
 */
@ConfigurationProperties("aulaquest.identity")
public record IdentitySettings(
		@DefaultValue Jwt jwt,
		String frontUrl,
		@DefaultValue("PT10M") Duration accessTtl,
		@DefaultValue("P7D") Duration refreshTtl,
		@DefaultValue("PT30S") Duration refreshReuseGrace,
		@DefaultValue("12") int bcryptStrength,
		@DefaultValue Cookies cookies,
		@DefaultValue SecondFactor secondFactor) {

	public IdentitySettings {
		if (frontUrl == null || frontUrl.isBlank()) {
			throw new IllegalArgumentException("Falta aulaquest.identity.front-url: la dirección del front.");
		}
		frontUrl = frontUrl.endsWith("/") ? frontUrl.substring(0, frontUrl.length() - 1) : frontUrl;
	}

	/** @param secret clave de firma del token de acceso: obligatoria, de 32 bytes o más */
	public record Jwt(String secret) {
	}

	/** @param secure solo el perfil local lo apaga, porque corre sin HTTPS */
	public record Cookies(@DefaultValue("true") boolean secure) {
	}

	/**
	 * @param emailEnabled si al entrar se pide un código por correo. Prendido salvo que se apague a
	 *     propósito (el perfil local y los tests lo apagan); una organización puede salirse de esto
	 */
	public record SecondFactor(@DefaultValue("true") boolean emailEnabled) {
	}
}
