package com.aulaquest.platform.infrastructure.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.aulaquest.platform.spi.files.DiskFile;
import com.aulaquest.platform.spi.files.FileStore;
import com.aulaquest.platform.spi.files.StoredFile;

/**
 * El {@link FileStore} de los tests de integración. Apagado, contesta el de la aplicación, que no tiene carpeta; un test
 * que necesita archivos lo prende mientras corre y lo vuelve a apagar. El contexto sigue siendo uno.
 */
public class SwitchableFiles implements FileStore {

	/** En {@code target}: se borra con {@code clean}. */
	public static final Path DIR = Path.of("target", "archivos-test").toAbsolutePath();

	private final FileStore configured;
	private volatile FileStore current;

	SwitchableFiles(FileStore configured) {
		this.configured = configured;
		this.current = configured;
	}

	/** Con carpeta y con el disco siempre holgado; cerrar lo apaga. */
	public AutoCloseable on() {
		try {
			// La aplicación no crea la carpeta: tiene que estar.
			Files.createDirectories(DIR);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		current = new DiskFileStore(DIR.toString(), root -> new DiskFileStore.Space(1L << 40, 1L << 40));
		return () -> current = configured;
	}

	@Override
	public boolean available() {
		return current.available();
	}

	@Override
	public StoredFile store(InputStream content, long maxBytes, Consumer<Path> check) {
		return current.store(content, maxBytes, check);
	}

	@Override
	public InputStream open(UUID id) {
		return current.open(id);
	}

	@Override
	public void delete(UUID id) {
		current.delete(id);
	}

	@Override
	public List<DiskFile> files() {
		return current.files();
	}

	@Override
	public void deleteUnfinished(Instant before) {
		current.deleteUnfinished(before);
	}
}
