package com.aulaquest.grading.domain.rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Lo que comparten las reglas de los textos que entran a {@code grading}. */
final class Texts {

	private Texts() {
	}

	/** Caracteres como los cuenta {@code varchar(n)} en PostgreSQL: puntos de código (una sílaba hangul es uno). */
	static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	/**
	 * Un texto que PostgreSQL guarda tal cual: sin caracteres de control (el NUL no entra en {@code text} ni en
	 * {@code varchar}) y bien formado.
	 */
	static boolean isPlain(String text) {
		return text.chars().noneMatch(c -> Character.isISOControl((char) c)) && isWellFormed(text);
	}

	/** Sin mitades sueltas de un par sustituto: el driver las cambiaría por {@code ?} y no se guardaría lo mismo. */
	static boolean isWellFormed(String text) {
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (Character.isHighSurrogate(c)) {
				if (i + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(i + 1))) {
					return false;
				}
				i++;
			} else if (Character.isLowSurrogate(c)) {
				return false;
			}
		}
		return true;
	}

	/** Solo los caracteres de {@code allowed}, en ASCII. */
	static boolean onlyAscii(String text, String allowed) {
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			boolean letterOrDigit = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
			if (!letterOrDigit && allowed.indexOf(c) < 0) {
				return false;
			}
		}
		return true;
	}

	static int utf8Bytes(String text) {
		return text.getBytes(StandardCharsets.UTF_8).length;
	}

	static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("La JVM no tiene SHA-256.", e);
		}
	}

	/**
	 * Agrega un campo al hash con su largo adelante: así {@code ("ab", "c")} y {@code ("a", "bc")} no dan lo
	 * mismo. Un {@code null} es distinto del texto vacío.
	 */
	static void add(MessageDigest digest, String value) {
		if (value == null) {
			digest.update((byte) 0);
			return;
		}
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		digest.update((byte) 1);
		digest.update(java.nio.ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
		digest.update(bytes);
	}

	static String hex(MessageDigest digest) {
		return HexFormat.of().formatHex(digest.digest());
	}
}
