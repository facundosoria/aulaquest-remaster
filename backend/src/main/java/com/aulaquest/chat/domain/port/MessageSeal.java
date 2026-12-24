package com.aulaquest.chat.domain.port;

import java.util.Optional;

/**
 * Cifra y descifra el texto de un mensaje para guardarlo. El contexto dice de qué fila es: no se guarda, pero un valor
 * solo se abre con el mismo con que se cerró.
 */
public interface MessageSeal {

	/** El valor que se guarda. Dos llamadas con el mismo texto dan valores distintos. */
	String seal(String text, String context);

	/** El texto, o vacío si no se puede: clave que no está, valor tocado o contexto que no es el suyo. */
	Optional<String> open(String sealed, String context);

	/** El id de la clave de un valor bien formado cuando esa clave no está configurada. */
	Optional<String> missingKey(String sealed);

	/** Si un texto guardado sin cifrar (una base de desarrollo anterior al cifrado) se da por bueno. */
	boolean readsPlaintext();
}
