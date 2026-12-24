package com.aulaquest.chat.domain.port;

import java.util.UUID;

/** A quién se le dice que un mensaje no se pudo leer, para que el operador se entere. Nunca lleva texto ni claves. */
public interface UnreadableMessages {

	/**
	 * {@code MISSING_KEY}: la clave con que se escribió no está configurada (se arregla reponiéndola).
	 * {@code NOT_AUTHENTIC}: el valor está tocado, movido de fila o mal formado. {@code PLAINTEXT}: está sin cifrar.
	 */
	enum Reason { MISSING_KEY, NOT_AUTHENTIC, PLAINTEXT }

	/** @param keyId el id de la clave que falta; nulo en los demás motivos */
	void add(UUID messageId, Reason reason, String keyId);
}
