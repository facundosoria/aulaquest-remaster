package com.aulaquest.grading.domain.rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * El lease de un trabajo: un secreto al azar que el worker recibe al tomarlo y presenta en cada pedido de ese trabajo
 * ({@code grading/plan.md}, "Enfoque"). Son 32 bytes al azar en base64url sin relleno (43 caracteres); en la base
 * queda solo su SHA-256, como los demás tokens al azar ({@code PLAN.md} §11 n.º 17). Vence a los segundos del
 * trabajo más 150: los 30 de arranque y margen del worker ({@code services/sandbox/grader-agent/.../run/RunnerContainer.java:32-34})
 * y 120 como el vigía viejo de {@code RUNNING} ({@code services/sandbox/api/src/main/resources/application.properties:120}).
 *
 * @param token  lo que recibe el worker; no se guarda
 * @param hash   el SHA-256 del token, en hexadecimal (64 caracteres)
 */
public record Lease(String token, String hash, Instant expiresAt) {

	public static final int TOKEN_BYTES = 32;
	public static final int TOKEN_LENGTH = 43;
	public static final long MARGIN_SECONDS = 150;

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

	public static Lease issue(Instant now, int timeoutSeconds) {
		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		String token = ENCODER.encodeToString(bytes);
		return new Lease(token, hashOf(token), expiry(now, timeoutSeconds));
	}

	public static Instant expiry(Instant now, int timeoutSeconds) {
		return now.plusSeconds(timeoutSeconds + MARGIN_SECONDS);
	}

	/**
	 * El hash de lo que presentó el worker, si tiene la forma de un lease: 43 caracteres del alfabeto base64url. Lo
	 * demás (vacío, más largo, otro alfabeto) es vacío y no llega a la base.
	 */
	public static Optional<String> hashOfPresented(String presented) {
		if (presented == null || presented.length() != TOKEN_LENGTH || !Texts.onlyAscii(presented, "-_")) {
			return Optional.empty();
		}
		return Optional.of(hashOf(presented));
	}

	/** Compara dos hashes en tiempo constante. */
	public static boolean sameHash(String presentedHash, String storedHash) {
		if (presentedHash == null || storedHash == null) {
			return false;
		}
		return MessageDigest.isEqual(presentedHash.getBytes(StandardCharsets.US_ASCII),
				storedHash.getBytes(StandardCharsets.US_ASCII));
	}

	static String hashOf(String token) {
		MessageDigest digest = Texts.sha256();
		digest.update(token.getBytes(StandardCharsets.US_ASCII));
		return Texts.hex(digest);
	}
}
