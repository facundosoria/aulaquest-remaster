package com.aulaquest.identity.domain;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Qué texto legal se puede guardar. Los largos se cuentan como la base: un emoji es un carácter. No se toca nada del
 * texto: queda como llegó.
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
		}
		return raw;
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
