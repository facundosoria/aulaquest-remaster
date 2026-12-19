package com.aulaquest.economy.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * El texto que queda en el libro por un ajuste manual: el del concepto o, con {@link GrantConcept#OTHER},
 * el motivo que escribió quien lo hizo, como el viejo ({@code acc/services/impl/coins/CoinGrantServiceImpl.java:108-123}).
 */
public final class GrantConcepts {

	/** Lo que entra en la descripción de un asiento ({@code varchar(100)}), contado en caracteres. */
	public static final int MAX_REASON = 100;

	private GrantConcepts() {
	}

	/**
	 * @param reason solo con {@code OTHER}, y ahí obligatorio: hasta 100 caracteres sin los espacios de
	 *     las puntas
	 * @return el texto del asiento
	 * @throws ProblemException {@code validation-error} si falta algo, el concepto no vale para la
	 *     operación o el motivo sobra, falta o es largo
	 */
	public static String description(GrantConcept concept, GrantOperation operation, String reason) {
		if (concept == null || operation == null) {
			throw invalid("Faltan la operación o el concepto.");
		}
		if (!concept.admits(operation)) {
			throw invalid("El concepto " + concept + " no vale para " + operation + ".");
		}
		if (!concept.requiresReason()) {
			if (reason != null) {
				throw invalid("El motivo escrito va solo con el concepto OTHER.");
			}
			return concept.label();
		}
		String trimmed = reason == null ? "" : reason.strip();
		if (trimmed.isEmpty()) {
			throw invalid("Con el concepto OTHER hay que escribir el motivo.");
		}
		return limited(trimmed, "El motivo");
	}

	/**
	 * Un texto optativo de hasta 100 caracteres, sin los espacios de las puntas; vacío es {@code null}.
	 *
	 * @param what cómo se llama el campo en el mensaje de error
	 */
	public static String optional(String text, String what) {
		if (text == null || text.isBlank()) {
			return null;
		}
		return limited(text.strip(), what);
	}

	private static String limited(String text, String what) {
		if (text.codePointCount(0, text.length()) > MAX_REASON) {
			throw invalid(what + " tiene como mucho " + MAX_REASON + " caracteres.");
		}
		return text;
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
