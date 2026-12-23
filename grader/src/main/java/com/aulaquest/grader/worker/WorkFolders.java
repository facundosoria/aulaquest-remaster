package com.aulaquest.grader.worker;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.function.ToLongFunction;

import com.aulaquest.grader.archive.Folders;

/**
 * Las carpetas de los trabajos de un worker, todas bajo una propia de su {@code worker.id}. Un candado sobre esa
 * carpeta impide dos workers con el mismo id a la vez en la máquina: se barrerían los trabajos entre sí.
 */
public final class WorkFolders implements AutoCloseable {

	/**
	 * Lo libre que se pide antes de tomar un trabajo: dos lugares, cada uno con dos tar de hasta 10 MiB y un proyecto
	 * armado de hasta 50 MiB por archivo.
	 */
	static final long MIN_FREE_BYTES = 256L * 1024 * 1024;

	private static final String JOB = "job-";

	private final Path root;
	private final FileChannel lock;
	private final PrintStream log;
	private final ToLongFunction<Path> free;

	private WorkFolders(Path root, FileChannel lock, PrintStream log, ToLongFunction<Path> free) {
		this.root = root;
		this.lock = lock;
		this.log = log;
		this.free = free;
	}

	/**
	 * Toma la carpeta del worker y borra los trabajos que quedaron de antes.
	 *
	 * @param temporary la carpeta temporal de la máquina
	 * @throws IOException no se puede usar, o la tiene otro proceso
	 */
	public static WorkFolders open(Path temporary, String workerId, PrintStream log) throws IOException {
		return open(temporary, workerId, log, path -> path.toFile().getUsableSpace());
	}

	/** Con otra medida del lugar libre, para que un test llene el disco. */
	static WorkFolders open(Path temporary, String workerId, PrintStream log, ToLongFunction<Path> free)
			throws IOException {
		// Con prefijo y sufijo: un worker.id como ".." queda como un nombre más, y Windows no le recorta los puntos.
		Path root = temporary.resolve("aulaquest-grader-" + workerId + "-jobs");
		Files.createDirectories(root);
		// Si en su lugar hay un enlace o una juntura que puso otro usuario, lo de adentro no es de este worker.
		if (!Folders.isReal(root)) {
			throw new IOException("La carpeta de trabajo es un enlace.");
		}
		FileChannel channel = FileChannel.open(root.resolve("lock"), StandardOpenOption.CREATE,
				StandardOpenOption.WRITE);
		FileLock held = null;
		try {
			held = channel.tryLock();
		} catch (OverlappingFileLockException e) {
			// Lo tiene este mismo proceso: es lo mismo que si lo tuviera otro.
		} finally {
			if (held == null) {
				channel.close();
			}
		}
		if (held == null) {
			throw new IOException("Ya hay un worker con este worker.id en esta máquina.");
		}
		WorkFolders folders = new WorkFolders(root, channel, log, free);
		try (DirectoryStream<Path> left = Files.newDirectoryStream(root, JOB + "*")) {
			left.forEach(folders::delete);
		}
		return folders;
	}

	/**
	 * Lo que, de faltar, haría fallar a todos los trabajos: que la carpeta exista, se pueda escribir y tenga lugar.
	 *
	 * @throws IOException no sirve; el mensaje dice por qué
	 */
	public void check() throws IOException {
		boolean real;
		try {
			real = Folders.isReal(root);
		} catch (IOException e) {
			real = false;
		}
		if (!real) {
			throw new IOException("La carpeta de trabajo no existe o dejó de ser una carpeta; reiniciá el worker.");
		}
		try {
			// Con el prefijo de los trabajos: si el proceso muere acá, el arranque la borra.
			Path probe = Files.createTempFile(root, JOB + "sonda-", null);
			try {
				Files.write(probe, new byte[1]);
			} finally {
				Files.delete(probe);
			}
		} catch (IOException e) {
			throw new IOException("No se puede escribir en la carpeta de trabajo (" + e.getClass().getSimpleName()
					+ ").", e);
		}
		if (freeBytes() < MIN_FREE_BYTES) {
			throw new IOException("Falta lugar en el disco de la carpeta de trabajo.");
		}
	}

	/** Lo libre en el disco de la carpeta, con la medida de esta instancia. */
	long freeBytes() {
		return free.applyAsLong(root);
	}

	Path create(UUID jobId) throws IOException {
		return Files.createTempDirectory(root, JOB + jobId + "-");
	}

	/** Si algo no se puede borrar se avisa y queda para el próximo arranque. */
	void delete(Path folder) {
		try {
			Folders.delete(folder);
		} catch (IOException e) {
			log.println("grader: no se pudo borrar una carpeta de trabajo (" + e.getClass().getSimpleName() + ").");
		}
	}

	@Override
	public void close() throws IOException {
		lock.close();
	}
}
