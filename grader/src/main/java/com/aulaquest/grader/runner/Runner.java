package com.aulaquest.grader.runner;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;

/**
 * El corredor que va dentro del contenedor ({@code grading/T7e}): compila todo el {@code .java} del proyecto y corre
 * cada suite del plan con la consola de JUnit 5, en su JVM. No usa nada más que el JDK y esa consola.
 *
 * <p>Escribe en la salida estándar solo sus propias líneas, y los informes recién al final, con todas las suites
 * terminadas y sus procesos muertos (lo que lee {@code grading/T7f}):
 *
 * <pre>
 * grader1 compiled                               ya se pueden borrar las pruebas de /input
 * grader1 failed COMPILE                         no se corrió nada (o PLAN_UNKNOWN_CLASS, FORBIDDEN_PACKAGE...)
 * grader1 failed SHADOWS_TEST_NAME &lt;nombre&gt;      una clase del alumno tapa en las pruebas un nombre de Java o JUnit
 * grader1 suite &lt;id&gt; &lt;salida|TIMEOUT|OOM|ERROR&gt; &lt;informe en base64 | - si no hay | ! si no entra&gt;
 * grader1 whole &lt;id&gt;                             tras su suite: ningún contenedor de pruebas quedó sin terminar
 * grader1 end &lt;n&gt;                                la última línea, con cuántas líneas {@code suite} escribió antes
 * </pre>
 *
 * El código del alumno corre con el mismo usuario y puede escribir en esa salida a propósito: de cada suite vale la
 * última línea, que es la del corredor. Todo lo que imprimen las suites y {@code javac} va a la salida de error.
 *
 * <p><b>El registro del contenedor puede perder líneas del corredor.</b> Guarda 8 MiB y al rotar descarta todo, y el
 * código del alumno puede escribir directo en las salidas del corredor hasta que rote justo entre dos de sus líneas.
 * Por eso una corrida vale solo si salió con 0, termina en {@code grader1 end <n>} y trae una línea por cada suite
 * del plan: si falta alguna, no hay resultado bueno.
 *
 * <p>La falta de memoria del kernel la anota el corredor ({@code OOM}, o {@code failed OOM} al compilar): Docker puede
 * perder su aviso si el contenedor termina enseguida.
 */
public final class Runner {

	static final String MARK = "grader1 ";
	/** Lo más que se guarda de las clases compiladas, que se reescriben antes de cada suite. */
	static final long MAX_CLASS_BYTES = 16L * 1024 * 1024;
	/** Todos los informes juntos: en base64 ocupan la mitad de los 8 MiB del registro del contenedor. */
	static final int MAX_REPORT_BYTES = 3 * 1024 * 1024;
	/**
	 * Todo lo que el corredor reenvía de {@code javac} y de las suites, para que lo que imprimen no llene el registro.
	 * No frena a quien escribe directo en las salidas del corredor: ver arriba.
	 */
	static final int MAX_FORWARDED_BYTES = 128 * 1024;
	/** Desde acá, la salida de un proceso es la de una señal (137 es SIGKILL). */
	private static final int SIGNALED = 128;
	static final String REPORT = "TEST-junit-jupiter.xml";
	/** Falló la máquina con las clases ya compiladas y sin haber corrido nada del alumno: él no puede dar esta salida. */
	static final int MACHINE_EXIT = 70;

	/** El worker no sacó las pruebas. */
	private static final class NotRemoved extends IOException {

		private static final long serialVersionUID = 1L;

		NotRemoved(IOException cause) {
			super(cause.getMessage(), cause);
		}
	}

	/** El sistema donde corre: procesos de verdad, o de mentira en un test. */
	interface Host {

		/** Corre un proceso sin variables de entorno. Al volver no queda ningún otro proceso del trabajo. */
		Ran run(List<String> command, Path directory, Duration timeout) throws IOException, InterruptedException;

		/** Cuántos procesos del contenedor mató el kernel por memoria hasta ahora. */
		long oomKills() throws IOException;

		/** Espera a que el worker borre esos archivos. */
		void awaitRemoval(List<Path> files) throws IOException, InterruptedException;
	}

	/** @param exit la salida del proceso; nula si se pasó de su tiempo */
	record Ran(Integer exit, String output) {
	}

	record Suite(String id, Duration timeout, List<String> classes) {
	}

	private record Outcome(String id, String exit, byte[] report, boolean whole) {

		/** Sin informe que valga. */
		Outcome(String id, String exit) {
			this(id, exit, null, false);
		}
	}

	private final Path work;
	private final String junit;
	private final int heapMb;
	private final Host host;
	private final PrintStream out;
	private final PrintStream log;
	private int forwarded;

	Runner(Path work, String junit, int heapMb, Host host, PrintStream out, PrintStream log) {
		this.work = work;
		this.junit = junit;
		this.heapMb = heapMb;
		this.host = host;
		this.out = out;
		this.log = log;
	}

	public static void main(String[] args) throws Exception {
		int exit = start(Sandbox::isContainer, () -> new Runner(Path.of("/work"),
				System.getProperty("grader.junit", "/libs/junit-platform-console-standalone.jar"),
				Integer.parseInt(System.getenv("SUITE_HEAP_MB")), new Sandbox(), System.out, System.err),
				Path.of(args[0]));
		if (exit != 0) {
			System.exit(exit);
		}
	}

	/** Mata todos los procesos que ve: fuera de un contenedor sería una catástrofe, y ahí no se arma nada. */
	static int start(BooleanSupplier container, Supplier<Runner> runner, Path plan)
			throws IOException, InterruptedException {
		if (!container.getAsBoolean()) {
			System.err.println("El corredor solo corre dentro de su contenedor.");
			return 64;
		}
		try {
			runner.get().run(plan);
		} catch (NotRemoved e) {
			System.err.println(e.getMessage());
			return MACHINE_EXIT;
		}
		return 0;
	}

	/** Cualquier excepción sale del proceso con un código distinto de 0, sin {@code grader1 end}. */
	void run(Path plan) throws IOException, InterruptedException {
		Path input = plan.toAbsolutePath().getParent();
		List<Suite> suites = new ArrayList<>();
		List<Path> tests = new ArrayList<>();
		for (String line : Files.readAllLines(plan, UTF_8)) {
			String[] words = line.split(" ");
			switch (words[0]) {
				case "suite" -> suites.add(new Suite(words[1], Duration.ofSeconds(Long.parseLong(words[2])),
						List.of(words).subList(3, words.length)));
				case "test" -> tests.add(input.resolve(words[1]));
				default -> throw new IOException("Línea del plan que no se entiende.");
			}
		}
		Map<String, byte[]> classes;
		try {
			classes = compile(input, suites, tests);
		} catch (OutOfMemoryError | StackOverflowError e) {
			// Sin hilos no es por el proyecto: cuántos crea el corredor no depende de él y nada suyo corrió todavía.
			if (String.valueOf(e.getMessage()).contains("native thread")) {
				throw e;
			}
			// Lo que no entra en el corredor lo trajo el proyecto: se dice, para que no pase por falla de la máquina.
			log.println("El corredor no puede con este proyecto: " + e.getClass().getSimpleName());
			classes = null;
			line("failed CLASSES_TOO_LARGE");
		}
		int reported = 0;
		if (classes != null) {
			List<Path> hidden = new ArrayList<>(tests);
			hidden.add(plan.toAbsolutePath());
			line("compiled");
			// Recién acá corre código del alumno: las fuentes de las pruebas ya no tienen que estar.
			try {
				host.awaitRemoval(hidden);
			} catch (IOException e) {
				throw new NotRemoved(e);
			}
			List<Outcome> outcomes = new ArrayList<>();
			int budget = MAX_REPORT_BYTES;
			for (int i = 0; i < suites.size(); i++) {
				Outcome outcome = suite(suites.get(i), work.resolve("s" + i), classes, budget);
				budget -= outcome.report() == null ? 0 : outcome.report().length;
				outcomes.add(outcome);
			}
			for (Outcome outcome : outcomes) {
				byte[] report = outcome.report();
				line("suite " + outcome.id() + " " + outcome.exit() + " " + (report == null ? "-"
						: report.length == 0 ? "!" : Base64.getEncoder().encodeToString(report)));
				if (outcome.whole()) {
					line("whole " + outcome.id());
				}
				reported++;
			}
		}
		line("end " + reported);
	}

	private void line(String text) {
		// El salto de adelante corta lo que otro proceso haya dejado a medio escribir.
		out.print("\n" + MARK + text + "\n");
		out.flush();
	}

	/** @return las clases compiladas; nulo si ya se dijo por qué no se corre nada */
	private Map<String, byte[]> compile(Path input, List<Suite> suites, List<Path> tests)
			throws IOException, InterruptedException {
		// Antes que nada: sin la consola, javac diría que las pruebas no compilan y sería una nota en cero.
		Reserved reserved = Reserved.of(Path.of(junit));
		List<Path> sources = sources(input);
		Path build = Files.createDirectories(work.resolve("build"));
		Path temporary = Files.createDirectories(work.resolve("tmp"));
		List<String> arguments = new ArrayList<>(List.of("-proc:none", "-nowarn", "-encoding", "UTF-8", "-d",
				quoted(build), "-classpath", quoted(Path.of(junit))));
		sources.forEach(source -> arguments.add(quoted(source)));
		Path file = Files.write(work.resolve("javac.args"), arguments, UTF_8);
		long killed = host.oomKills();
		Ran javac = host.run(List.of(tool("javac"), "-J-Xmx" + heapMb + "m", "-J-XX:-UsePerfData",
				"-J-Djava.io.tmpdir=" + temporary, "@" + file), work, Duration.ofHours(1));
		forward(javac.output().replace(input.toString() + input.getFileSystem().getSeparator(), ""));
		if (javac.exit() == null || javac.exit() != 0) {
			boolean memory = host.oomKills() > killed;
			// Muerto por una señal sin falta de memoria: no se sabe por qué, y no es un error del alumno.
			if (!memory && javac.exit() != null && javac.exit() >= SIGNALED) {
				throw new IOException("javac murió por una señal.");
			}
			line(memory ? "failed OOM" : "failed COMPILE");
			return null;
		}
		// El plan solo puede nombrar clases que vinieron en el archivo de pruebas: una del alumno con ese nombre
		// en otro archivo ya habría fallado al compilar por repetida. Una prueba que no se compiló no declara nada.
		List<Path> compiledTests = tests.stream().filter(sources::contains).toList();
		Set<String> declared = declared(compiledTests);
		if (!suites.stream().allMatch(suite -> declared.containsAll(suite.classes()))) {
			line("failed PLAN_UNKNOWN_CLASS");
			return null;
		}
		Map<String, byte[]> classes = read(build, reserved);
		if (classes == null) {
			return null;
		}
		Optional<String> shadow = Shadows.find(compiledTests, build, junit, declared, reserved);
		if (shadow.isPresent()) {
			log.println(shadow.get() + " tapa en las pruebas un nombre de Java o de JUnit, y no se puede saber cuál "
					+ "esperaban: hay que cambiarle el nombre, o las pruebas tienen que importarla por su nombre.");
			line("failed SHADOWS_TEST_NAME " + shadow.get());
			return null;
		}
		return classes;
	}

	private static List<Path> sources(Path input) throws IOException {
		List<Path> sources = new ArrayList<>();
		Files.walkFileTree(input, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
				return !directory.equals(input) && directory.getFileName().toString().startsWith(".")
						? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
				String name = file.getFileName().toString();
				if (attributes.isRegularFile() && name.endsWith(".java") && !name.equals("module-info.java")) {
					sources.add(file);
				}
				return FileVisitResult.CONTINUE;
			}
		});
		sources.sort(null);
		return sources;
	}

	private static String quoted(Path path) {
		return '"' + path.toString().replace("\\", "\\\\").replace("\"", "\\\"") + '"';
	}

	private static String tool(String name) {
		return Path.of(System.getProperty("java.home"), "bin", name).toString();
	}

	/** Los nombres completos de las clases de primer nivel de esos archivos. Solo los lee: no ejecuta nada. */
	private static Set<String> declared(List<Path> files) throws IOException {
		Set<String> names = new HashSet<>();
		if (files.isEmpty()) {
			return names;
		}
		JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
		try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, UTF_8)) {
			JavacTask task = (JavacTask) compiler.getTask(null, manager, diagnostic -> {
			}, List.of("-proc:none"), null, manager.getJavaFileObjectsFromPaths(files));
			for (CompilationUnitTree unit : task.parse()) {
				String prefix = unit.getPackageName() == null ? "" : unit.getPackageName() + ".";
				for (Tree type : unit.getTypeDecls()) {
					if (type instanceof ClassTree declaration) {
						names.add(prefix + declaration.getSimpleName());
					}
				}
			}
		}
		return names;
	}

	private Map<String, byte[]> read(Path build, Reserved reserved) throws IOException {
		Map<String, byte[]> classes = new LinkedHashMap<>();
		List<Path> files;
		try (var walk = Files.walk(build)) {
			files = walk.filter(Files::isRegularFile).toList();
		}
		long total = 0;
		for (Path file : files) {
			String name = build.relativize(file).toString().replace('\\', '/');
			if (reserved.forbids(name)) {
				log.println(name + " usa un nombre de paquete de Java o de JUnit: hay que cambiarle el nombre o el "
						+ "paquete.");
				line("failed FORBIDDEN_PACKAGE");
				return null;
			}
			total += Files.size(file);
			if (total > MAX_CLASS_BYTES) {
				line("failed CLASSES_TOO_LARGE");
				return null;
			}
			classes.put(name, Files.readAllBytes(file));
		}
		return classes;
	}

	private Outcome suite(Suite suite, Path folder, Map<String, byte[]> classes, int budget)
			throws InterruptedException {
		Ran ran;
		try {
			// Nada de una suite llega a la siguiente: ni archivos que llenen /work ni clases cambiadas.
			clear(work);
			Path compiled = Files.createDirectories(folder.resolve("classes"));
			for (Map.Entry<String, byte[]> file : classes.entrySet()) {
				Path target = compiled.resolve(file.getKey());
				Files.createDirectories(target.getParent());
				Files.write(target, file.getValue());
			}
			// Carpeta actual vacía y sin /input en el classpath: no hay datos ni recursos del alumno que leer.
			Path current = Files.createDirectories(folder.resolve("run"));
			Path temporary = Files.createDirectories(folder.resolve("tmp"));
			Path reports = folder.resolve("out");
			List<String> command = new ArrayList<>(List.of(tool("java"), "-Xmx" + heapMb + "m",
					"-XX:+ExitOnOutOfMemoryError", "-XX:+DisableAttachMechanism", "-XX:-UsePerfData",
					"-Djava.io.tmpdir=" + temporary, "-cp", junit + System.getProperty("path.separator") + compiled,
					"org.junit.platform.console.ConsoleLauncher", "execute", "--disable-banner",
					"--disable-ansi-colors", "--fail-if-no-tests", "--reports-dir=" + reports));
			suite.classes().forEach(name -> command.add("--select-class=" + name));
			long killed = host.oomKills();
			ran = host.run(command, current, suite.timeout());
			forward(ran.output());
			// El informe de una suite cortada o sin memoria puede estar a medias: no se manda.
			if (ran.exit() == null) {
				return new Outcome(suite.id(), "TIMEOUT");
			}
			if (ran.exit() >= SIGNALED && host.oomKills() > killed) {
				return new Outcome(suite.id(), "OOM");
			}
			return new Outcome(suite.id(), ran.exit().toString(), report(reports.resolve(REPORT), budget),
					ConsoleSummary.whole(ran.output()));
		} catch (IOException | UncheckedIOException e) {
			log.println("El corredor no pudo correr la suite " + suite.id() + ": " + e.getClass().getSimpleName());
			return new Outcome(suite.id(), "ERROR");
		}
	}

	/** @return nulo si no hay informe, vacío si no entra */
	private static byte[] report(Path file, int budget) throws IOException {
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
			return null;
		}
		try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
			byte[] bytes = in.readNBytes(budget + 1);
			return bytes.length > budget ? new byte[0] : bytes;
		}
	}

	private void forward(String output) {
		byte[] bytes = output.getBytes(UTF_8);
		int size = Math.min(bytes.length, MAX_FORWARDED_BYTES - forwarded);
		forwarded += size;
		log.write(bytes, bytes.length - size, size);
		log.flush();
	}

	/**
	 * Vacía una carpeta sin seguir enlaces. No baja más de un nivel: lo más hondo lo sube antes a la raíz, así que
	 * ninguna ruta pasa de {@code PATH_MAX} por muchas carpetas anidadas que haya. Lo que no se puede borrar queda, y
	 * la suite usa una carpeta nueva.
	 */
	private static void clear(Path root) {
		Deque<Path> folders = new ArrayDeque<>(List.of(root));
		int moved = 0;
		while (!folders.isEmpty()) {
			Path folder = folders.poll();
			unlock(folder);
			try (var children = Files.newDirectoryStream(folder)) {
				for (Path child : children) {
					if (!Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) {
						child.toFile().delete();
					} else if (folder.equals(root)) {
						folders.add(child);
					} else {
						unlock(child);
						Path up;
						do {
							up = root.resolve("hondo-" + moved++);
						} while (Files.exists(up, LinkOption.NOFOLLOW_LINKS));
						folders.add(Files.move(child, up));
					}
				}
			} catch (IOException e) {
				// Se sigue con lo que haya.
			}
			if (!folder.equals(root)) {
				folder.toFile().delete();
			}
		}
	}

	private static void unlock(Path directory) {
		directory.toFile().setReadable(true);
		directory.toFile().setWritable(true);
		directory.toFile().setExecutable(true);
	}
}
