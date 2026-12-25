package com.aulaquest.platform.spi.files;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que implementa <b>cada</b> módulo que guarda archivos con {@link FileStore}: sin esto, la limpieza nocturna toma
 * sus archivos como de nadie y los borra. Cada respuesta es de la organización puesta en el hilo, y ante una duda tiene
 * que fallar: una respuesta incompleta hace borrar de más.
 */
public interface FileReferences {

	/** Los archivos que se están usando. */
	Set<UUID> inUse();

	/** Los que se borraron y todavía están anotados, con la hora en que se borraron. */
	Map<UUID, Instant> deleted();

	/** Saca las anotaciones de lo que ya no está en el disco. */
	void forget(Collection<UUID> ids);
}
