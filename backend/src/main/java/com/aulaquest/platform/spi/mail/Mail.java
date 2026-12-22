package com.aulaquest.platform.spi.mail;

/**
 * Un correo de texto. Las plantillas con diseño llegan con una spec siguiente de {@code notifications}.
 *
 * <p>Los topes son los de la bandeja de salida ({@code platform_mail_outbox}): un destinatario de hasta 320
 * caracteres (el máximo de una dirección), un asunto de hasta 200 y un texto de hasta 20.000. Pasarse es un error
 * de programación de quien arma el correo, no de un usuario: lanza {@link IllegalArgumentException}.
 */
public record Mail(String to, String subject, String text) {

	public static final int MAX_TO = 320;
	public static final int MAX_SUBJECT = 200;
	public static final int MAX_TEXT = 20_000;

	public Mail {
		require(to, "El destinatario", MAX_TO);
		require(subject, "El asunto", MAX_SUBJECT);
		require(text, "El texto", MAX_TEXT);
	}

	private static void require(String value, String what, int max) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(what + " del correo no puede faltar.");
		}
		if (value.codePointCount(0, value.length()) > max) {
			throw new IllegalArgumentException(what + " del correo tiene como mucho " + max + " caracteres.");
		}
	}
}
