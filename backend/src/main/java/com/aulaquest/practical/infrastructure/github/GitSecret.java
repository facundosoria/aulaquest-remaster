package com.aulaquest.practical.infrastructure.github;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Un secreto de Git en memoria: la clave privada y el client secret de la App, y los tokens ({@link GitToken}). El
 * valor sale solo por {@link #reveal()}, que es del paquete. Todo lo demás muestra lo mismo para cualquier secreto:
 * {@code toString()}, un texto armado con él, un record que lo tiene adentro y su JSON. No es serializable.
 */
class GitSecret {

	private final String value;

	GitSecret(String value) {
		this.value = value == null ? "" : value;
	}

	/** Lo usa Spring al leer la configuración. No falla nunca: el error de Spring mostraría el valor. */
	public static GitSecret valueOf(String raw) {
		return new GitSecret(raw);
	}

	final String reveal() {
		return value;
	}

	final boolean isBlank() {
		return value.isBlank();
	}

	@JsonValue
	@Override
	public final String toString() {
		return "[oculto]";
	}
}
