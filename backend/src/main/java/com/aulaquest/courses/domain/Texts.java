package com.aulaquest.courses.domain;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/** Los textos que llegan de un pedido: sin espacios alrededor y con un largo máximo. */
final class Texts {

	private Texts() {
	}

	/** @return el texto sin espacios alrededor; vacío o {@code null} es un error del pedido */
	static String required(String value, int max, String what) {
		String clean = optional(value, max, what);
		if (clean == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, what + " es obligatorio.");
		}
		return clean;
	}

	/** @return el texto sin espacios alrededor, o {@code null} si no trae nada */
	static String optional(String value, int max, String what) {
		if (value == null || value.isBlank()) {
			return null;
		}
		String clean = value.strip();
		if (clean.length() > max) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, what + " admite hasta " + max + " caracteres.");
		}
		return clean;
	}
}
