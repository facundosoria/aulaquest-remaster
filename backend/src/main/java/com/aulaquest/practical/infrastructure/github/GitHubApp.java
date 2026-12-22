package com.aulaquest.practical.infrastructure.github;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/** La GitHub App de la instalación, con sus dos secretos. No es un record: no muestra lo que tiene. */
final class GitHubApp {

	/** GitHub acepta hasta 10 minutos. */
	private static final Duration JWT_LIFETIME = Duration.ofMinutes(9);
	/** Por si el reloj de GitHub está atrasado respecto de este. */
	private static final Duration CLOCK_DRIFT = Duration.ofMinutes(1);

	private final String id;
	private final String slug;
	private final String clientId;
	private final PrivateKey privateKey;
	private final GitSecret clientSecret;

	GitHubApp(String id, String slug, String clientId, PrivateKey privateKey, GitSecret clientSecret) {
		this.id = id;
		this.slug = slug;
		this.clientId = clientId;
		this.privateKey = privateKey;
		this.clientSecret = clientSecret;
	}

	String slug() {
		return slug;
	}

	String clientId() {
		return clientId;
	}

	GitSecret clientSecret() {
		return clientSecret;
	}

	/** El JWT con el que la App se presenta (RS256). Se arma uno por pedido y no se guarda. */
	GitToken jwt(Instant now) {
		String unsigned = base64("{\"alg\":\"RS256\",\"typ\":\"JWT\"}") + "."
				+ base64("{\"iat\":" + now.minus(CLOCK_DRIFT).getEpochSecond()
						+ ",\"exp\":" + now.plus(JWT_LIFETIME).getEpochSecond() + ",\"iss\":\"" + id + "\"}");
		try {
			Signature signature = Signature.getInstance("SHA256withRSA");
			signature.initSign(privateKey);
			signature.update(unsigned.getBytes(StandardCharsets.US_ASCII));
			return GitToken.of(unsigned + "." + base64(signature.sign()));
		} catch (GeneralSecurityException e) {
			// Sin la causa: es un error sobre la clave.
			throw new IllegalStateException("No se pudo firmar el JWT de la GitHub App.");
		}
	}

	private static String base64(String text) {
		return base64(text.getBytes(StandardCharsets.UTF_8));
	}

	private static String base64(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
