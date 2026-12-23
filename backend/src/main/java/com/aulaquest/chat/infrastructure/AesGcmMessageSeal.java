package com.aulaquest.chat.infrastructure;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.aulaquest.chat.domain.port.MessageSeal;

/**
 * AES-256-GCM del JDK. Se guarda {@code v1:{idDeClave}:{base64(nonce | cifrado | etiqueta)}}, con un nonce al azar por
 * valor y el contexto como datos autenticados. El id de clave viaja con cada valor: se escribe con la activa y cada
 * clave configurada sigue leyendo lo suyo. Los errores de configuración nombran la propiedad y nunca su valor ni la
 * causa.
 */
final class AesGcmMessageSeal implements MessageSeal {

	private static final String PREFIX = "aulaquest.chat.encryption.";
	private static final String VERSION = "v1";
	private static final String TRANSFORMATION = "AES/GCM/NoPadding";
	private static final int KEY_BYTES = 32;
	/** Lo que miden 32 bytes en Base64, con su {@code =}. */
	private static final int KEY_BASE64 = 44;
	private static final int NONCE_BYTES = 12;
	private static final int TAG_BITS = 128;
	private static final Pattern KEY_ID = Pattern.compile("[A-Za-z0-9-]{1,32}");

	private final Map<String, SecretKey> keys;
	private final String activeKey;
	private final boolean development;
	private final SecureRandom random = new SecureRandom();

	private AesGcmMessageSeal(Map<String, SecretKey> keys, String activeKey, boolean development) {
		this.keys = keys;
		this.activeKey = activeKey;
		this.development = development;
	}

	/**
	 * @param configuredKeys {@code id:base64} separadas por coma
	 * @param active el id con el que se escribe
	 * @param development en {@code local} y {@code test}: admite una clave de desarrollo y los textos sin cifrar
	 * @throws IllegalStateException si falta algo o una clave no sirve
	 */
	static AesGcmMessageSeal of(String configuredKeys, String active, boolean development) {
		if (configuredKeys == null || configuredKeys.isBlank()) {
			throw invalid("keys", "falta (AULAQUEST_CHAT_ENCRYPTION_KEYS)");
		}
		Map<String, SecretKey> keys = new HashMap<>();
		for (String entry : configuredKeys.split(",", -1)) {
			int separator = entry.indexOf(':');
			String id = separator < 0 ? "" : entry.substring(0, separator).strip();
			if (!KEY_ID.matcher(id).matches()) {
				throw invalid("keys", "lleva pares id:base64 separados por coma, con id de letras, números o guiones");
			}
			String encoded = entry.substring(separator + 1).strip();
			byte[] material = decode(encoded);
			if (encoded.length() != KEY_BASE64 || material.length != KEY_BYTES) {
				throw invalid("keys", "tiene una clave que no son " + KEY_BYTES + " bytes en base64 (" + KEY_BASE64
						+ " caracteres)");
			}
			if (Arrays.equals(material, new byte[KEY_BYTES])) {
				throw invalid("keys", "tiene una clave de ceros");
			}
			if (!development && isText(material)) {
				throw invalid("keys", "tiene una clave de texto (la de desarrollo o una contraseña): se genera al azar");
			}
			if (keys.put(id, new SecretKeySpec(material, "AES")) != null) {
				throw invalid("keys", "repite un id de clave");
			}
		}
		String activeKey = active == null ? "" : active.strip();
		if (!keys.containsKey(activeKey)) {
			throw invalid("active-key", "tiene que nombrar una de las claves (AULAQUEST_CHAT_ENCRYPTION_ACTIVE_KEY)");
		}
		return new AesGcmMessageSeal(Map.copyOf(keys), activeKey, development);
	}

	@Override
	public String seal(String text, String context) {
		byte[] nonce = new byte[NONCE_BYTES];
		random.nextBytes(nonce);
		try {
			Cipher cipher = cipher(Cipher.ENCRYPT_MODE, keys.get(activeKey), nonce, context);
			byte[] sealed = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
			byte[] payload = Arrays.copyOf(nonce, NONCE_BYTES + sealed.length);
			System.arraycopy(sealed, 0, payload, NONCE_BYTES, sealed.length);
			return VERSION + ":" + activeKey + ":" + Base64.getEncoder().encodeToString(payload);
		}
		catch (GeneralSecurityException impossible) {
			throw new IllegalStateException("No se pudo cifrar un mensaje", impossible);
		}
	}

	@Override
	public Optional<String> open(String sealed, String context) {
		String[] parts = sealed.split(":", 3);
		SecretKey key = parts.length == 3 && VERSION.equals(parts[0]) ? keys.get(parts[1]) : null;
		if (key == null) {
			return Optional.empty();
		}
		byte[] payload = decode(parts[2]);
		if (payload.length < NONCE_BYTES + TAG_BITS / 8) {
			return Optional.empty();
		}
		try {
			Cipher cipher = cipher(Cipher.DECRYPT_MODE, key, Arrays.copyOf(payload, NONCE_BYTES), context);
			return Optional.of(new String(cipher.doFinal(payload, NONCE_BYTES, payload.length - NONCE_BYTES),
					StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException tampered) {
			return Optional.empty();
		}
	}

	@Override
	public Optional<String> missingKey(String sealed) {
		String[] parts = sealed.split(":", 3);
		// El id sale de la base: solo se repite si tiene la forma de un id, así no se copia cualquier cosa al log.
		return parts.length == 3 && VERSION.equals(parts[0]) && KEY_ID.matcher(parts[1]).matches()
				&& !keys.containsKey(parts[1]) ? Optional.of(parts[1]) : Optional.empty();
	}

	Set<String> keyIds() {
		return keys.keySet();
	}

	String activeKey() {
		return activeKey;
	}

	@Override
	public boolean readsPlaintext() {
		return development;
	}

	private static Cipher cipher(int mode, SecretKey key, byte[] nonce, String context) throws GeneralSecurityException {
		Cipher cipher = Cipher.getInstance(TRANSFORMATION);
		cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
		cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
		return cipher;
	}

	/** Vacío si no es base64. */
	private static byte[] decode(String base64) {
		try {
			return Base64.getDecoder().decode(base64);
		}
		catch (IllegalArgumentException invalid) {
			return new byte[0];
		}
	}

	/**
	 * Si los bytes son un texto UTF-8 que se puede escribir a mano (con letras como la ñ y saltos de línea): es la clave
	 * de desarrollo o una contraseña. 32 bytes al azar no lo son nunca en la práctica.
	 */
	private static boolean isText(byte[] material) {
		try {
			return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(material)).codePoints()
					.allMatch(c -> Character.isWhitespace(c) || !Character.isISOControl(c));
		}
		catch (CharacterCodingException binary) {
			return false;
		}
	}

	private static IllegalStateException invalid(String name, String problem) {
		return new IllegalStateException(PREFIX + name + " " + problem + ".");
	}
}
