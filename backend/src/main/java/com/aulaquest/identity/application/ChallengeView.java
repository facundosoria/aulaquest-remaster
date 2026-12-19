package com.aulaquest.identity.application;

import java.time.Instant;
import java.util.UUID;

/**
 * Un login que espera el código del correo.
 *
 * @param maskedEmail a dónde se mandó, sin mostrarlo entero: {@code a***@escuela.test}
 */
public record ChallengeView(UUID id, String maskedEmail, Instant expiresAt) {

	static String mask(String email) {
		int at = email.indexOf('@');
		return email.charAt(0) + "***" + email.substring(at);
	}
}
