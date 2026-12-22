package com.aulaquest.grader.job;

import java.util.regex.Pattern;

/** El secreto de un trabajo tomado. Solo viaja en su encabezado: {@link #toString()} no lo dice. */
public record Lease(String value) {

	private static final Pattern BASE64URL = Pattern.compile("[A-Za-z0-9_-]{1,128}");

	public Lease {
		if (value == null || !BASE64URL.matcher(value).matches()) {
			throw new IllegalArgumentException("El lease no tiene la forma esperada.");
		}
	}

	@Override
	public String toString() {
		return "Lease[oculto]";
	}
}
