package com.aulaquest.grader.archive;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Arma la carpeta del proyecto de un trabajo: el código del alumno y, encima, las pruebas. Los dos archivos se leen y
 * revisan enteros antes de escribir el primer byte; si algo falla no queda nada. No ejecuta nada y no usa los
 * permisos del archivo.
 *
 * <p>Del archivo de pruebas solo entra lo que está bajo {@code tests/}, sin ese prefijo: la rama {@code tests} del
 * sistema viejo trae ahí las pruebas privadas
 * ({@code services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/workspace/provisioning/CompositePrivateTests.java:28-29})
 * y lo demás puede ser una copia del punto de partida, que pisaría la solución. Del alumno no entran su
 * {@code tests/} ({@code services/sandbox/grader-agent/.../run/JavaBundle.java}), sus {@code .class} y {@code .jar}
 * ({@code services/sandbox/runner/.../workspace/StudentProjectCopier.java}) ni nada que choque con una prueba: ganan
 * las pruebas.
 */
public final class ProjectAssembler {

	private static final String TESTS = "tests/";

	/**
	 * @param testFiles las rutas que vinieron del archivo de pruebas
	 * @param ignored   cuántos archivos del alumno no entraron
	 */
	public record Project(Path directory, List<String> testFiles, int ignored) {
	}

	private ProjectAssembler() {
	}

	/**
	 * @param directory no tiene que existir
	 * @throws ArchiveRejected el trabajo se devuelve {@code REJECTED}
	 * @throws IOException     falla de la máquina (disco): no es culpa del archivo
	 */
	public static Project assemble(InputStream source, InputStream tests, Path directory)
			throws ArchiveRejected, IOException {
		Map<String, byte[]> student = TarReader.read(source, "SOURCE");
		Map<String, byte[]> hidden = new LinkedHashMap<>();
		PathTree taken = new PathTree();
		TarReader.read(tests, "TESTS").forEach((path, content) -> {
			if (path.startsWith(TESTS)) {
				String relative = path.substring(TESTS.length());
				hidden.put(relative, content);
				taken.add(List.of(relative.split("/")), true);
			}
		});
		if (hidden.isEmpty()) {
			throw new ArchiveRejected("TESTS_EMPTY");
		}
		Map<String, byte[]> project = new LinkedHashMap<>();
		student.forEach((path, content) -> {
			if (isStudentSource(path) && !taken.clashes(List.of(path.split("/")))) {
				project.put(path, content);
			}
		});
		int ignored = student.size() - project.size();
		project.putAll(hidden);
		write(directory, project);
		return new Project(directory, List.copyOf(hidden.keySet()), ignored);
	}

	private static boolean isStudentSource(String path) {
		String lower = path.toLowerCase(Locale.ROOT);
		return !lower.startsWith(TESTS) && !lower.endsWith(".class") && !lower.endsWith(".jar");
	}

	static void write(Path directory, Map<String, byte[]> files) throws IOException {
		Files.createDirectory(directory);
		boolean done = false;
		try {
			for (Map.Entry<String, byte[]> file : files.entrySet()) {
				Path target = directory.resolve(file.getKey());
				Files.createDirectories(target.getParent());
				Files.write(target, file.getValue(), StandardOpenOption.CREATE_NEW);
			}
			readableByTheContainer(directory);
			done = true;
		} finally {
			if (!done) {
				delete(directory);
			}
		}
	}

	/** El contenedor corre como otro usuario: lee todo y no ejecuta nada, sea cual sea la {@code umask}. */
	private static void readableByTheContainer(Path directory) throws IOException {
		if (!FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			return;
		}
		try (Stream<Path> paths = Files.walk(directory)) {
			for (Path path : (Iterable<Path>) paths::iterator) {
				Files.setPosixFilePermissions(path,
						PosixFilePermissions.fromString(Files.isDirectory(path) ? "rwxr-xr-x" : "rw-r--r--"));
			}
		}
	}

	private static void delete(Path directory) throws IOException {
		try (Stream<Path> paths = Files.walk(directory)) {
			for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(path);
			}
		}
	}
}
