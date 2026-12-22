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
import java.util.Set;
import java.util.stream.Stream;

/**
 * Arma la carpeta del proyecto de un trabajo: el código del alumno y, encima, las pruebas. Los dos archivos se leen y
 * revisan enteros antes de escribir el primer byte; si algo falla no queda nada. No ejecuta nada y no usa los
 * permisos del archivo.
 *
 * <p>Qué entra de cada archivo es una lista de lo permitido, copiada del sistema viejo (rutas desde
 * {@code services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/run/}). Del archivo de pruebas,
 * solo los {@code .java} que están bajo {@code tests/}, sin ese prefijo, y fuera de {@code reference/}
 * ({@code TestLanguage.java:12-17} y {@code :51-53}): la solución del docente nunca entra, porque el corredor
 * compila todo {@code .java} y chocaría con la del alumno, y lo demás, como {@code grading.yml}, el código del alumno
 * lo podría leer. Del alumno, solo las extensiones de un proyecto Java, sin su {@code tests/} ni las carpetas que no
 * viajan ({@code JavaBundle.java:22-29} y {@code :98-101}), y sin nada que choque con una prueba: ganan las pruebas.
 */
public final class ProjectAssembler {

	private static final String TESTS = "tests/";
	private static final String REFERENCE = "reference/";
	private static final List<String> STUDENT_EXTENSIONS = List.of(".java", ".properties", ".sql", ".yml", ".yaml",
			".json", ".xml", ".txt", ".csv", ".html");
	private static final Set<String> SKIPPED_FOLDERS = Set.of(".git", ".idea", ".mvn", "node_modules");
	/** Salida de compilación, salvo bajo {@code src/}, donde son nombres de paquete válidos. */
	private static final Set<String> BUILD_OUTPUT = Set.of("target", "build");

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
			if (isTestSource(path)) {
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

	private static boolean isTestSource(String path) {
		return path.startsWith(TESTS) && path.endsWith(".java")
				&& !path.substring(TESTS.length()).toLowerCase(Locale.ROOT).startsWith(REFERENCE);
	}

	private static boolean isStudentSource(String path) {
		List<String> segments = List.of(path.toLowerCase(Locale.ROOT).split("/"));
		return !path.toLowerCase(Locale.ROOT).startsWith(TESTS)
				&& !isInSkippedFolder(segments.subList(0, segments.size() - 1))
				&& STUDENT_EXTENSIONS.stream().anyMatch(path::endsWith);
	}

	private static boolean isInSkippedFolder(List<String> folders) {
		boolean underSources = false;
		for (String folder : folders) {
			if (SKIPPED_FOLDERS.contains(folder) || (!underSources && BUILD_OUTPUT.contains(folder))) {
				return true;
			}
			underSources |= folder.equals("src");
		}
		return false;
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
