package com.aulaquest.grading.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import org.springframework.stereotype.Component;

/**
 * Reconoce la credencial del worker en el encabezado {@code Authorization}. Es el único lugar que la compara: guarda
 * su SHA-256 y compara el SHA-256 de lo presentado con {@link MessageDigest#isEqual}, que no corta en el primer byte
 * distinto. Lo presentado tiene que ser {@code Bearer } (así, con una mayúscula y un espacio) seguido de la credencial;
 * cualquier otra forma, igual que la credencial sin configurar, no se reconoce.
 */
@Component
public class WorkerCredential {

	private static final String SCHEME = "Bearer ";

	private final byte[] expectedHash;

	public WorkerCredential(WorkerSettings settings) {
		this.expectedHash = settings.workerToken() == null ? null : sha256(settings.workerToken());
	}

	public boolean accepts(String authorization) {
		if (expectedHash == null || authorization == null || !authorization.startsWith(SCHEME)) {
			return false;
		}
		return MessageDigest.isEqual(sha256(authorization.substring(SCHEME.length())), expectedHash);
	}

	private static byte[] sha256(String value) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("La JVM no tiene SHA-256.", e);
		}
	}
}
