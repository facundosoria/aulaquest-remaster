package com.aulaquest.practical.infrastructure.github;

import com.aulaquest.practical.domain.port.GitHostException;
import com.aulaquest.practical.domain.port.GitHostException.Reason;

/**
 * Una credencial con la que se llama a GitHub: el JWT de la App, un token de instalación o el de usuario del canje.
 * Vive en memoria y no sale de este paquete.
 */
final class GitToken extends GitSecret {

	static final int MAX_LENGTH = 4096;

	private GitToken(String value) {
		super(value);
	}

	/**
	 * Solo caracteres ASCII visibles: con otro, el cliente HTTP rechazaría el encabezado con un error que muestra el
	 * valor.
	 *
	 * @throws GitHostException {@code UNAVAILABLE} si no tiene la forma de un token
	 */
	static GitToken of(String raw) {
		if (raw == null || raw.isEmpty() || raw.length() > MAX_LENGTH
				|| !raw.chars().allMatch(c -> c > ' ' && c < 0x7f)) {
			throw new GitHostException(Reason.UNAVAILABLE, null);
		}
		return new GitToken(raw);
	}
}
