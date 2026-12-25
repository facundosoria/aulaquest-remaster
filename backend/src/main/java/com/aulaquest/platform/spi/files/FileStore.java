package com.aulaquest.platform.spi.files;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * La única pieza que toca el disco. No sabe de cursos ni de permisos: quien la usa mira antes quién puede. El nombre en
 * disco lo pone ella; el original es un dato de quien guarda. Un archivo no se modifica.
 *
 * <p>Sin carpeta disponible, todo lo demás lanza {@link FileProblem#FILES_UNAVAILABLE}.
 */
public interface FileStore {

	boolean available();

	/**
	 * Recibe el archivo, lo revisa y recién ahí lo deja guardado: si algo falla no queda nada.
	 *
	 * @param maxBytes un byte más es {@code payload-too-large}, sin leer el resto; vacío es {@code validation-error}
	 * @param check mira el archivo recibido y lanza si no lo quiere ({@link FileTypes#check})
	 */
	StoredFile store(InputStream content, long maxBytes, Consumer<Path> check);

	InputStream open(UUID id);

	/** No es un error que ya no esté. */
	void delete(UUID id);
}
