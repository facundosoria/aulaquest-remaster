package com.aulaquest.practical.infrastructure.github;

import java.io.ByteArrayOutputStream;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/** Lee la clave privada de la App. GitHub la entrega en PKCS#1; Java solo lee PKCS#8, que es la misma envuelta. */
final class AppPrivateKey {

	private static final int MIN_BITS = 2048;
	private static final byte[] VERSION_AND_RSA = HexFormat.of().parseHex("020100300d06092a864886f70d0101010500");
	private static final int SEQUENCE = 0x30;
	private static final int OCTET_STRING = 0x04;

	private AppPrivateKey() {
	}

	/** Vacío si no es una clave RSA que sirva. No dice por qué: el motivo podría llevar un pedazo de la clave. */
	static Optional<PrivateKey> parse(GitSecret pem) {
		String text = pem.reveal().strip();
		try {
			Optional<byte[]> pkcs8 = body(text, "PRIVATE KEY")
					.or(() -> body(text, "RSA PRIVATE KEY").map(AppPrivateKey::wrap));
			if (pkcs8.isEmpty()) {
				return Optional.empty();
			}
			PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8.get()));
			return key instanceof RSAPrivateKey rsa && rsa.getModulus().bitLength() >= MIN_BITS
					? Optional.of(key) : Optional.empty();
		} catch (GeneralSecurityException | IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	private static Optional<byte[]> body(String pem, String type) {
		String begin = "-----BEGIN " + type + "-----";
		String end = "-----END " + type + "-----";
		if (!pem.startsWith(begin) || !pem.endsWith(end) || pem.length() < begin.length() + end.length()) {
			return Optional.empty();
		}
		String base64 = pem.substring(begin.length(), pem.length() - end.length()).replaceAll("\\s", "");
		return Optional.of(Base64.getDecoder().decode(base64));
	}

	private static byte[] wrap(byte[] pkcs1) {
		byte[] key = der(OCTET_STRING, pkcs1);
		byte[] content = new byte[VERSION_AND_RSA.length + key.length];
		System.arraycopy(VERSION_AND_RSA, 0, content, 0, VERSION_AND_RSA.length);
		System.arraycopy(key, 0, content, VERSION_AND_RSA.length, key.length);
		return der(SEQUENCE, content);
	}

	/** Etiqueta, largo en dos bytes (el contenido, de 2048 bits o más, nunca entra en la forma corta) y contenido. */
	private static byte[] der(int tag, byte[] content) {
		if (content.length < 0x100 || content.length > 0xffff) {
			throw new IllegalArgumentException("Largo fuera de lo esperado.");
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream(content.length + 4);
		out.write(tag);
		out.write(0x82);
		out.write(content.length >> 8);
		out.write(content.length);
		out.writeBytes(content);
		return out.toByteArray();
	}
}
