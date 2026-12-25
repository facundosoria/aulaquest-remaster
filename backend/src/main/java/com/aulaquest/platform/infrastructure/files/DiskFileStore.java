package com.aulaquest.platform.infrastructure.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.files.DiskFile;
import com.aulaquest.platform.spi.files.FileProblem;
import com.aulaquest.platform.spi.files.FileStore;
import com.aulaquest.platform.spi.files.StoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Los archivos en {@code <carpeta>/<2 primeras letras del id>/<id>}. Nada de la ruta sale de afuera. Se escriben primero
 * en {@code <carpeta>/tmp} y se mueven enteros: con la aplicación cortada a la mitad, ahí queda lo único a medias.
 *
 * <p>La carpeta tiene que existir: no se crea. Una que falta suele ser un disco sin montar, y creándola el material
 * terminaría en el disco del sistema, que nadie copia.
 */
class DiskFileStore implements FileStore {

	private static final Logger log = LoggerFactory.getLogger(DiskFileStore.class);
	private static final String TEMPORARY = "tmp";
	/** En un disco grande, el 10 % es mucho más de lo que hace falta dejar libre. */
	private static final long ENOUGH_FREE = 5L << 30;

	/** La carpeta, o {@code null} si los archivos están apagados. */
	private final Path root;
	private final Function<Path, Space> space;
	private final Supplier<UUID> ids;

	record Space(long usable, long total) {
	}

	DiskFileStore(String dir, Function<Path, Space> space) {
		this(dir, space, UUID::randomUUID);
	}

	/** @param ids de dónde salen los nombres; un test los elige para que dos subidas caigan en la misma subcarpeta */
	DiskFileStore(String dir, Function<Path, Space> space, Supplier<UUID> ids) {
		this.ids = ids;
		this.root = prepare(dir);
		this.space = space;
	}

	private static Path prepare(String dir) {
		if (dir == null || dir.isBlank()) {
			log.info("Sin AULAQUEST_FILES_DIR: los archivos están apagados.");
			return null;
		}
		try {
			Path root = Path.of(dir).toAbsolutePath().normalize();
			if (!Files.isDirectory(root)) {
				log.warn("La carpeta de AULAQUEST_FILES_DIR no existe: los archivos están apagados hasta que exista y "
						+ "se reinicie.");
				return null;
			}
			// Solo adentro de la que ya está.
			if (!Files.isDirectory(root.resolve(TEMPORARY))) {
				Files.createDirectory(root.resolve(TEMPORARY));
			}
			Files.delete(Files.createTempFile(root.resolve(TEMPORARY), "prueba-", ""));
			return root;
		}
		catch (IOException | InvalidPathException e) {
			log.warn("No se puede escribir en la carpeta de archivos: quedan apagados. {}", e.getClass().getName());
			return null;
		}
	}

	@Override
	public boolean available() {
		// Se mira cada vez: un disco que se desmontó deja la carpeta vacía.
		return root != null && Files.isDirectory(root.resolve(TEMPORARY));
	}

	@Override
	public StoredFile store(InputStream content, long maxBytes, Consumer<Path> check) {
		requireAvailable();
		Space disk = space.apply(root);
		// Libre al menos el 10 %, o 5 GB si es menos, después de guardar el más grande que puede llegar.
		if (disk.usable() - maxBytes < Math.min(disk.total() / 10, ENOUGH_FREE)) {
			log.warn("El disco de los archivos tiene menos del 10 % y menos de 5 GB libres: no se aceptan subidas.");
			throw unavailable("No queda lugar en el servidor para subir archivos.");
		}
		UUID id = ids.get();
		Path temporary = null;
		Path moved = null;
		try {
			temporary = Files.createTempFile(root.resolve(TEMPORARY), "subida-", "");
			MessageDigest digest = sha256();
			long size = receive(content, temporary, maxBytes, digest);
			check.accept(temporary);
			Path target = path(id);
			// Sin crear la raíz: si desapareció, falla en vez de rehacerla.
			createIfMissing(target.getParent());
			Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
			moved = target;
			force(target.getParent());
			force(root);
			moved = null;
			return new StoredFile(id, size, HexFormat.of().formatHex(digest.digest()));
		}
		catch (IOException | UncheckedIOException failed) {
			// Lo que manda el cliente ya se trató al leerlo: esto es el disco, lleno o que dejó de estar.
			log.error("No se pudo guardar un archivo: {}", failed.getClass().getName(), failed);
			throw unavailable("No se pudo guardar el archivo en el servidor. Probá más tarde.");
		}
		finally {
			discard(temporary);
			discard(moved);
		}
	}

	/** Dos subidas pueden estrenar a la vez la misma subcarpeta: que ya esté no es una falla. */
	static void createIfMissing(Path directory) throws IOException {
		try {
			Files.createDirectory(directory);
		}
		catch (FileAlreadyExistsException already) {
			// La creó otra subida.
		}
	}

	/** Fuerza a disco la carpeta, para que el nombre sobreviva a un corte de luz. Windows no deja abrir una. */
	private static void force(Path directory) throws IOException {
		FileChannel channel;
		try {
			channel = FileChannel.open(directory, StandardOpenOption.READ);
		}
		catch (IOException notAllowed) {
			return;
		}
		try (channel) {
			channel.force(true);
		}
	}

	@Override
	public InputStream open(UUID id) {
		requireAvailable();
		try {
			return Files.newInputStream(path(id));
		}
		catch (NoSuchFileException missing) {
			log.error("Falta en el disco el archivo {}", id);
			throw unavailable("Ese archivo no está disponible.");
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Override
	public void delete(UUID id) {
		requireAvailable();
		try {
			Files.deleteIfExists(path(id));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Override
	public List<DiskFile> files() {
		requireAvailable();
		List<DiskFile> found = new ArrayList<>();
		try (DirectoryStream<Path> folders = Files.newDirectoryStream(root, DiskFileStore::isOwnFolder)) {
			for (Path folder : folders) {
				String prefix = folder.getFileName().toString();
				if (prefix.length() != 2) {
					continue;
				}
				try (DirectoryStream<Path> inside = Files.newDirectoryStream(folder, Files::isRegularFile)) {
					for (Path file : inside) {
						UUID id = idOf(file.getFileName().toString());
						if (id != null && path(id).equals(file)) {
							found.add(new DiskFile(id, Files.getLastModifiedTime(file).toInstant()));
						}
					}
				}
			}
		}
		catch (IOException | DirectoryIteratorException e) {
			// A medias no sirve: quien limpia no tiene que creer que lo que falta no está.
			throw new IllegalStateException("No se pudo recorrer la carpeta de archivos.", e);
		}
		return found;
	}

	/**
	 * Una carpeta de verdad. Un enlace (también una unión de Windows, que Java da como carpeta "otra") lleva afuera, y
	 * lo de afuera no se lista: la limpieza no lo puede borrar.
	 */
	private static boolean isOwnFolder(Path path) throws IOException {
		BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
		return attributes.isDirectory() && !attributes.isOther();
	}

	private static UUID idOf(String name) {
		try {
			UUID id = UUID.fromString(name);
			return id.toString().equals(name) ? id : null;
		}
		catch (IllegalArgumentException notOurs) {
			return null;
		}
	}

	@Override
	public void deleteUnfinished(Instant before) {
		requireAvailable();
		try (DirectoryStream<Path> unfinished = Files.newDirectoryStream(root.resolve(TEMPORARY), "subida-*")) {
			for (Path file : unfinished) {
				if (Files.getLastModifiedTime(file).toInstant().isBefore(before)) {
					discard(file);
				}
			}
		}
		catch (IOException | DirectoryIteratorException e) {
			log.warn("No se pudieron revisar las subidas a medias: {}", e.getClass().getName());
		}
	}

	private Path path(UUID id) {
		String name = id.toString();
		return root.resolve(name.substring(0, 2)).resolve(name);
	}

	private void requireAvailable() {
		if (!available()) {
			throw unavailable("Los archivos no están disponibles en este servidor.");
		}
	}

	/** Copia al temporal, cuenta y fuerza a disco. */
	private static long receive(InputStream content, Path temporary, long maxBytes, MessageDigest digest)
			throws IOException {
		try (FileChannel out = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
			byte[] block = new byte[64 * 1024];
			long size = 0;
			for (int read = read(content, block); read >= 0; read = read(content, block)) {
				size += read;
				if (size > maxBytes) {
					throw new ProblemException(ProblemType.PAYLOAD_TOO_LARGE,
							"El archivo pasa de " + maxBytes + " bytes.");
				}
				digest.update(block, 0, read);
				for (ByteBuffer pending = ByteBuffer.wrap(block, 0, read); pending.hasRemaining();) {
					out.write(pending);
				}
			}
			if (size == 0) {
				throw new ProblemException(ProblemType.VALIDATION_ERROR, "El archivo está vacío.");
			}
			out.force(true);
			return size;
		}
	}

	/** Que se corte quien manda no es una falla del servidor. */
	private static int read(InputStream content, byte[] block) {
		try {
			return content.read(block);
		}
		catch (IOException cut) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El archivo no llegó entero.");
		}
	}

	private static void discard(Path leftover) {
		if (leftover == null) {
			return;
		}
		try {
			Files.deleteIfExists(leftover);
		}
		catch (IOException e) {
			// Queda en el disco: la limpieza lo saca. No tapa el error que se esté propagando.
			log.warn("No se pudo borrar un archivo a medias: {}", e.getClass().getName());
		}
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static ProblemException unavailable(String detail) {
		return new ProblemException(FileProblem.FILES_UNAVAILABLE, detail);
	}
}
