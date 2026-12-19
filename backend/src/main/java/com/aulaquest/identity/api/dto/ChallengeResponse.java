package com.aulaquest.identity.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.identity.application.ChallengeView;

/**
 * Falta el código del correo para terminar de entrar.
 *
 * @param maskedEmail a qué buzón se mandó, sin mostrarlo entero
 */
public record ChallengeResponse(UUID challengeId, String maskedEmail, Instant expiresAt) {

	public static ChallengeResponse of(ChallengeView challenge) {
		return new ChallengeResponse(challenge.id(), challenge.maskedEmail(), challenge.expiresAt());
	}
}
