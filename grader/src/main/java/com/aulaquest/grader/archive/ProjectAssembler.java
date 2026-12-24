package com.aulaquest.grader.archive;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Arma la carpeta del proyecto de un trabajo: el código del alumno y, encima, las pruebas; para probar la solución del
 * docente, entre los dos va lo de {@code tests/reference/} (ver {@link Code}). Los dos archivos se leen y
 * revisan enteros antes de escribir el primer byte; si algo falla no queda nada. No ejecuta nada y no usa los
 * permisos del archivo.
 *
 * <p>Qué entra de cada archivo es una lista de lo permitido, copiada del sistema viejo (rutas desde
 * {@code services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/run/}). Del archivo de pruebas,
 * solo los {@code .java} que están bajo {@code tests/}, sin ese prefijo, y fuera de {@code reference/}
 * ({@code TestLanguage.java:12-17} y {@code :51-53}): la solución del docente nunca entra en una entrega, porque el corredor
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
	 * Qué código se corre. {@code STUDENT}: el del alumno. {@code REFERENCE}: {@code main} con lo de
	 * {@code tests/reference/} puesto encima, sin ese prefijo ({@code grading-confianza}, criterio 5); de la solución
	 * entra lo mismo que entraría de un alumno.
	 */
	public enum Code {
		STUDENT, REFERENCE
	}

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
		return assemble(source, tests, directory, Code.STUDENT);
	}

	/**
	 * @param directory no tiene que existir
	 * @throws ArchiveRejected el trabajo se devuelve {@code REJECTED}
	 * @throws IOException     falla de la máquina (disco): no es culpa del archivo
	 */
	public static Project assemble(InputStream source, InputStream tests, Path directory, Code code)
			throws ArchiveRejected, IOException {
		Map<String, byte[]> student = TarReader.read(source, "SOURCE");
		Map<String, byte[]> hidden = new LinkedHashMap<>();
		Map<String, byte[]> reference = new LinkedHashMap<>();
		PathTree taken = new PathTree();
		TarReader.read(tests, "TESTS").forEach((path, content) -> {
			if (isTestSource(path)) {
				String relative = path.substring(TESTS.length());
				hidden.put(relative, content);
				taken.add(List.of(relative.split("/")), true);
			} else if (code == Code.REFERENCE && isReference(path)) {
				reference.put(path.substring(TESTS.length() + REFERENCE.length()), content);
			}
		});
		if (hidden.isEmpty()) {
			throw new ArchiveRejected("TESTS_EMPTY");
		}
		if (code == Code.REFERENCE) {
			student = overlay(student, reference);
		}
		Map<String, byte[]> project = new LinkedHashMap<>();
		student.forEach((path, content) -> {
			if (isStudentSource(path) && !taken.clashes(List.of(path.split("/")))) {
				project.put(path, content);
			}
		});
		if (code == Code.REFERENCE
				&& reference.keySet().stream().noneMatch(path -> path.endsWith(".java") && project.containsKey(path))) {
			throw new ArchiveRejected("REFERENCE_EMPTY");
		}
		int ignored = student.size() - project.size();
		project.putAll(hidden);
		write(directory, project);
		return new Project(directory, List.copyOf(hidden.keySet()), ignored);
	}

	private static boolean isTestSource(String path) {
		return path.startsWith(TESTS) && path.endsWith(".java")
				&& !path.substring(TESTS.length()).toLowerCase(Locale.ROOT).startsWith(REFERENCE);
	}

	private static boolean isReference(String path) {
		return path.startsWith(TESTS)
				&& path.substring(TESTS.length()).toLowerCase(Locale.ROOT).startsWith(REFERENCE);
	}

	/**
	 * {@code main} con la solución encima: la solución reemplaza lo que tiene el mismo nombre, sin distinguir mayúsculas.
	 * Cada archivo ya se topó al leer cada tar; acá se vuelven a contar los dos juntos, con los topes de uno. Si algo de
	 * {@code main} que iba a viajar desapareciera sin que la solución lo reemplace (un archivo suyo donde había una
	 * carpeta, o una carpeta escrita con otras mayúsculas), se rechaza.
	 */
	private static Map<String, byte[]> overlay(Map<String, byte[]> main, Map<String, byte[]> reference)
			throws ArchiveRejected {
		PathTree taken = new PathTree();
		reference.keySet().forEach(path -> taken.add(List.of(path.split("/")), true));
		Set<String> replaced = reference.keySet().stream().map(path -> path.toLowerCase(Locale.ROOT))
				.collect(Collectors.toSet());
		if (main.keySet().stream().anyMatch(path -> isStudentSource(path) && taken.clashes(List.of(path.split("/")))
				&& !replaced.contains(path.toLowerCase(Locale.ROOT)))) {
			throw new ArchiveRejected("REFERENCE_HIDES_FOLDER");
		}
		Map<String, byte[]> joined = new LinkedHashMap<>(reference);
		main.forEach((path, content) -> {
			if (!taken.clashes(List.of(path.split("/")))) {
				joined.put(path, content);
			}
		});
		if (joined.size() > TarReader.MAX_ENTRIES) {
			throw new ArchiveRejected("SOURCE_TOO_MANY_ENTRIES");
		}
		if (joined.values().stream().mapToLong(content -> content.length).sum() > TarReader.MAX_TOTAL_BYTES) {
			throw new ArchiveRejected("SOURCE_TOTAL_TOO_LARGE");
		}
		return joined;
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

	static void delete(Path directory) throws IOException {
		Folders.delete(directory);
	}
}
