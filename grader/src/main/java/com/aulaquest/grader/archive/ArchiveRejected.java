package com.aulaquest.grader.archive;

/**
 * Un archivo que el worker no acepta (criterio 27). El motivo es el del resultado {@code REJECTED}: un código de
 * mayúsculas, dígitos y {@code _}, con {@code SOURCE_} o {@code TESTS_} adelante según de qué archivo es. No lleva
 * nada escrito por el alumno.
 */
public final class ArchiveRejected extends Exception {

	private static final long serialVersionUID = 1L;

	private final String reason;

	ArchiveRejected(String reason) {
		super(reason);
		this.reason = reason;
	}

	public String reason() {
		return reason;
	}
}
