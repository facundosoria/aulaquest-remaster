package com.aulaquest.identity.domain;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Qué texto legal se puede guardar. Los largos se cuentan como la base: un emoji es un carácter. No se toca nada del
 * texto: queda como llegó. Tiene que haber algo que se vea (lo publicado no se corrige, así que un texto en blanco
 * quedaría para siempre) y no entran los caracteres que invierten la lectura ({@code U+202A} a {@code U+202E},
 * {@code U+2066} a {@code U+2069}): lo que se lee tiene que ser lo que se guarda.
 */
public final class TermsText {

	public static final int MAX_CONTENT = 100_000;
	public static final int MAX_SUMMARY = 1_000;
	public static final int MIN_GRACE_DAYS = 7;
	public static final int MAX_GRACE_DAYS = 90;
	public static final int DEFAULT_GRACE_DAYS = 15;

	private TermsText() {
	}

	public static String content(String raw) {
		if (raw == null || raw.isBlank()) {
			throw invalid("El texto es obligatorio.");
		}
		return checked(raw, MAX_CONTENT, "El texto");
	}

	/** @return el resumen de cambios, o {@code null} si no vino o está en blanco */
	public static String summary(String raw) {
		return raw == null || raw.isBlank() ? null : checked(raw, MAX_SUMMARY, "El resumen de cambios");
	}

	/** @return el plazo para quien ya tiene cuenta; sin decirlo, {@value #DEFAULT_GRACE_DAYS} */
	public static int graceDays(Integer raw) {
		if (raw == null) {
			return DEFAULT_GRACE_DAYS;
		}
		if (raw < MIN_GRACE_DAYS || raw > MAX_GRACE_DAYS) {
			throw invalid("El plazo va de " + MIN_GRACE_DAYS + " a " + MAX_GRACE_DAYS + " días.");
		}
		return raw;
	}

	private static String checked(String raw, int max, String what) {
		if (raw.codePointCount(0, raw.length()) > max) {
			throw invalid(what + " admite hasta " + max + " caracteres.");
		}
		for (int i = 0; i < raw.length(); i++) {
			char c = raw.charAt(i);
			boolean lineBreak = c == '\n' || c == '\r' && i + 1 < raw.length() && raw.charAt(i + 1) == '\n';
			if (Character.isISOControl(c) && c != '\t' && !lineBreak) {
				throw invalid(what + " no puede llevar caracteres de control.");
			}
			if (c >= '\u202A' && c <= '\u202E' || c >= '\u2066' && c <= '\u2069') {
				throw invalid(what + " no puede llevar caracteres que cambian el sentido de la lectura.");
			}
		}
		if (raw.codePoints().noneMatch(TermsText::isVisible)) {
			throw invalid(what + " no tiene nada que se pueda leer.");
		}
		return raw;
	}

	/** Si se ve: letra, número, puntuación o símbolo. Hay unas letras y un símbolo que se dibujan en blanco. */
	private static boolean isVisible(int point) {
		if (point == 0x115F || point == 0x1160 || point == 0x3164 || point == 0xFFA0 || point == 0x2800) {
			return false;
		}
		return Character.isLetter(point) || switch (Character.getType(point)) {
			case Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER,
					Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
					Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION,
					Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION, Character.MATH_SYMBOL,
					Character.CURRENCY_SYMBOL, Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL -> true;
			default -> false;
		};
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
