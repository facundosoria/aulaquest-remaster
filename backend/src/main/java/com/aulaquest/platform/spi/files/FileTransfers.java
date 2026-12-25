package com.aulaquest.platform.spi.files;

import java.io.InputStream;
import java.util.UUID;

/**
 * El lugar que ocupa cada subida y cada bajada mientras dura: una transferencia lenta ocupa un hilo, y son pocos. Se
 * toma antes de empezar y se cierra siempre, termine como termine.
 */
public interface FileTransfers {

	/** @throws com.aulaquest.platform.spi.error.ProblemException {@link FileProblem#FILES_BUSY} */
	Transfer download(UUID accountId);

	/** @throws com.aulaquest.platform.spi.error.ProblemException {@link FileProblem#FILES_BUSY} */
	Transfer upload();

	interface Transfer extends AutoCloseable {

		/** Lo que se lea de acá se corta con un {@link java.io.IOException} al pasar el tiempo máximo. */
		InputStream limit(InputStream content);

		@Override
		void close();
	}
}
