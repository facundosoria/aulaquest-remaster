package com.aulaquest.identity.domain;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Hash con clave (HMAC-SHA256) para los valores que se adivinan probando: el código de seis dígitos
 * tiene un millón de valores y un email sale de una lista. Con un SHA-256 sin clave, quien lee la
 * base los recupera en menos de un segundo; con este, además necesita la clave, que no está en la
 * base. Los tokens de 32 bytes al azar no lo necesitan: ahí alcanza con {@link SecretToken#hash}.
 */
public final class KeyedHasher {

	private static final String ALGORITHM = "HmacSHA256";
	private static final String PURPOSE = "aulaquest.identity.keyed-hash";

	private final SecretKeySpec key;

	public KeyedHasher(byte[] key) {
		if (key == null || key.length < 32) {
			throw new IllegalArgumentException("La clave del hash tiene que tener al menos 32 bytes.");
		}
		this.key = new SecretKeySpec(key.clone(), ALGORITHM);
	}

	/**
	 * Una clave propia sacada de otro secreto de la instalación: así no hace falta configurar uno
	 * más, y la clave del hash no es la misma que firma los tokens.
	 */
	public static KeyedHasher derivedFrom(String installationSecret) {
		byte[] secret = installationSecret.getBytes(StandardCharsets.UTF_8);
		return new KeyedHasher(mac(new SecretKeySpec(secret, ALGORITHM), PURPOSE.getBytes(StandardCharsets.UTF_8)));
	}

	/** HMAC-SHA256 en hexadecimal: 64 caracteres. */
	public String hash(String value) {
		return HexFormat.of().formatHex(mac(key, value.getBytes(StandardCharsets.UTF_8)));
	}

	private static byte[] mac(SecretKeySpec key, byte[] value) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(key);
			return mac.doFinal(value);
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
