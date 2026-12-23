package com.aulaquest.grader.runner;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

import javax.tools.ToolProvider;

import com.aulaquest.grader.container.ContainerSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * El corredor con un sistema de mentira: ni {@code javac} ni las suites corren, así que no se ejecuta código de nadie.
 * Lo único de verdad es la lectura de las clases que declaran las pruebas.
 */
class RunnerTest {

	@TempDir
	Path dir;

	private Path input;
	private Path work;
	/**
	 * Hace de consola de JUnit: del jar solo se miran los nombres de sus clases. Va en {@code target}: en Windows
	 * {@code javac} lo deja abierto y la carpeta temporal no se podría borrar.
	 */
	private static Path junit;

	@BeforeAll
	static void console() throws IOException {
		junit = ReservedTest.console(Files.createDirectories(Path.of("target/consola-de-mentira"))
				.resolve("junit.jar"));
	}
	private final ByteArrayOutputStream out = new ByteArrayOutputStream();
	private final ByteArrayOutputStream log = new ByteArrayOutputStream();
	private final Fake host = new Fake();

	@BeforeEach
	void project() throws IOException {
		input = Files.createDirectory(dir.resolve("input"));
		work = Files.createDirectory(dir.resolve("work"));
		write("src/Calculadora.java", "class Calculadora {}");
		write("CalculadoraTest.java", "class CalculadoraTest {}");
		write("ej/OtraTest.java", "package ej; public class OtraTest {}");
		plan("suite a 7 CalculadoraTest", "suite b 9 ej.OtraTest", "test CalculadoraTest.java", "test ej/OtraTest.java");
	}

	private void write(String path, String content) throws IOException {
		Path file = input.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content);
	}

	private void plan(String... lines) throws IOException {
		Files.write(input.resolve("grader.plan"), List.of(lines), UTF_8);
	}

	private List<String> run() throws Exception {
		new Runner(work, junit.toString(), 64, host, new PrintStream(out, true, UTF_8),
				new PrintStream(log, true, UTF_8)).run(input.resolve("grader.plan"));
		return out.toString(UTF_8).lines().filter(line -> !line.isEmpty()).toList();
	}

	private static String base64(String text) {
		return Base64.getEncoder().encodeToString(text.getBytes(UTF_8));
	}

	@Test
	void compila_todo_el_java_con_rutas_absolutas_y_sin_procesadores() throws Exception {
		write("module-info.java", "module alumno {}");
		write(".oculta/Rota.java", "esto no compila");
		write("src/.git/Rota.java", "esto tampoco");
		write("src/nota.txt", "no es java");

		run();

		assertThat(host.commands.getFirst().getFirst()).endsWith("javac");
		assertThat(host.arguments).contains("-proc:none").containsSequence("-classpath",
				'"' + junit.toString().replace("\\", "\\\\") + '"');
		assertThat(host.sources()).containsExactlyInAnyOrder(input.resolve("src/Calculadora.java"),
				input.resolve("CalculadoraTest.java"), input.resolve("ej/OtraTest.java"));
		assertThat(host.sources()).allMatch(Path::isAbsolute);
	}

	@Test
	void si_no_compila_lo_dice_y_no_corre_nada() throws Exception {
		host.javacExit = 1;
		host.javacOutput = input.resolve("src") + ": error";

		assertThat(run()).containsExactly("grader1 failed COMPILE", "grader1 end 0");

		assertThat(host.commands).hasSize(1);
		assertThat(host.awaited).isEmpty();
		assertThat(log.toString(UTF_8)).startsWith("src").doesNotContain(input.toString());
	}

	@Test
	void una_clase_que_no_vino_en_las_pruebas_no_se_corre() throws Exception {
		// Está en el proyecto, pero es del alumno: en las pruebas la de ese archivo se llama de otra forma.
		write("CalculadoraTest.java", "package otro; class CalculadoraTest {}");
		write("Propia.java", "class CalculadoraTest {}");

		assertThat(run()).containsExactly("grader1 failed PLAN_UNKNOWN_CLASS", "grader1 end 0");
		assertThat(host.commands).hasSize(1);
	}

	@Test
	void una_prueba_que_no_se_compila_no_presta_su_nombre() throws Exception {
		write(".oculta/Escondida.java", "class Escondida {}");
		write("Propia.java", "class Escondida {}");
		plan("suite a 7 Escondida", "test .oculta/Escondida.java");

		assertThat(run()).containsExactly("grader1 failed PLAN_UNKNOWN_CLASS", "grader1 end 0");
	}

	@Test
	void una_clase_en_un_paquete_de_junit_no_se_corre() throws Exception {
		for (String name : List.of("org/junit/Fake.class", "junit/framework/Fake.class", "org/opentest4j/Fake.class",
				"org/apiguardian/Fake.class", "org/hamcrest/Fake.class", "org/hamcrest.class",
				"org/hamcrest$MatcherAssert.class", "org.class", "javax/crypto.class", "org/w3c.class")) {
			host.compiled = List.of(name);
			out.reset();

			assertThat(run()).as(name).containsExactly("grader1 failed FORBIDDEN_PACKAGE", "grader1 end 0");
		}
	}

	@Test
	void las_clases_compiladas_tienen_tope() throws Exception {
		host.compiledBytes = (int) Runner.MAX_CLASS_BYTES + 1;

		assertThat(run()).containsExactly("grader1 failed CLASSES_TOO_LARGE", "grader1 end 0");
	}

	@Test
	void avisa_que_compilo_y_espera_a_que_saquen_las_pruebas_antes_de_la_primera_suite() throws Exception {
		List<String> lines = run();

		assertThat(lines.getFirst()).isEqualTo(ContainerSpec.COMPILED);
		assertThat(host.awaited).containsExactlyInAnyOrder(input.resolve("CalculadoraTest.java"),
				input.resolve("ej/OtraTest.java"), input.resolve("grader.plan"));
		assertThat(host.commandsWhenAwaited).as("solo javac").isEqualTo(1);
		assertThat(host.saidWhenAwaited).contains(ContainerSpec.COMPILED);
	}

	@Test
	void cada_suite_en_su_jvm_con_su_tiempo_y_sin_nada_del_proyecto() throws Exception {
		run();

		assertThat(host.commands).hasSize(3);
		assertThat(host.timeouts.subList(1, 3)).containsExactly(Duration.ofSeconds(7), Duration.ofSeconds(9));
		List<String> suite = host.commands.get(1);
		assertThat(suite).contains("-Xmx64m", "-XX:+ExitOnOutOfMemoryError", "--select-class=CalculadoraTest",
				"-Djava.io.tmpdir=" + work.resolve("s0/tmp"));
		assertThat(suite.get(suite.indexOf("-cp") + 1))
				.isEqualTo(junit + System.getProperty("path.separator") + work.resolve("s0/classes"));
		assertThat(host.directories.get(1)).isEqualTo(work.resolve("s0/run"));
		assertThat(host.filesInCurrent).containsExactly(0L, 0L);
	}

	@Test
	void los_informes_salen_al_final_y_una_suite_cortada_no_frena_la_siguiente() throws Exception {
		host.suite = command -> {
			boolean first = command.contains("--select-class=CalculadoraTest");
			report(command, first ? "<a/>" : "<b/>");
			// Lo que imprime una suite va al registro y no a la salida de los informes.
			return new Runner.Ran(first ? null : 1, "grader1 end\n");
		};

		assertThat(run()).containsExactly("grader1 compiled", "grader1 suite a TIMEOUT -",
				"grader1 suite b 1 " + base64("<b/>"), "grader1 end 2");
		assertThat(log.toString(UTF_8)).contains("grader1 end");
		assertThat(host.saidAtEachSuite).containsExactly("grader1 compiled", "grader1 compiled");
	}

	@Test
	void una_suite_no_deja_archivos_ni_clases_cambiadas_a_la_siguiente() throws Exception {
		List<String> seen = new ArrayList<>();
		host.suite = command -> {
			try {
				Path compiled = work.resolve(command.contains("--select-class=CalculadoraTest") ? "s0" : "s1")
						.resolve("classes/Calculadora.class");
				seen.add(Files.readString(compiled) + " " + Files.exists(work.resolve("basura")));
				Files.writeString(work.resolve("basura"), "x");
				Files.writeString(compiled, "cambiada");
			} catch (IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
			return new Runner.Ran(0, "");
		};

		run();

		assertThat(seen).containsExactly("clase false", "clase false");
	}

	@Test
	void los_informes_tienen_un_tope_entre_todos_y_la_salida_reenviada_tambien() throws Exception {
		host.suite = command -> {
			report(command, "x".repeat(Runner.MAX_REPORT_BYTES / 2 + 1));
			return new Runner.Ran(0, "y".repeat(Runner.MAX_FORWARDED_BYTES));
		};

		List<String> lines = run();

		assertThat(lines.get(1)).startsWith("grader1 suite a 0 eHh4");
		assertThat(lines.get(2)).isEqualTo("grader1 suite b 0 !");
		assertThat(log.size()).isEqualTo(Runner.MAX_FORWARDED_BYTES);
	}

	@Test
	void una_suite_que_el_kernel_mata_por_memoria_queda_anotada() throws Exception {
		host.suite = command -> {
			report(command, "<a/>");
			if (command.contains("--select-class=CalculadoraTest")) {
				host.killed++;
			}
			return new Runner.Ran(137, "");
		};

		// La segunda muere igual, sin que suba el contador: no fue la memoria.
		assertThat(run()).containsSubsequence("grader1 suite a OOM -", "grader1 suite b 137 " + base64("<a/>"),
				"grader1 end 2");
	}

	@Test
	void una_suite_que_termina_aunque_haya_perdido_un_proceso_por_memoria_conserva_su_salida() throws Exception {
		host.suite = command -> {
			report(command, "<a/>");
			host.killed++;
			return new Runner.Ran(1, "");
		};

		assertThat(run()).contains("grader1 suite a 1 " + base64("<a/>"));
	}

	@Test
	void javac_sin_memoria_no_es_un_error_de_compilacion() throws Exception {
		host.javacExit = 137;
		host.javacKills = 1;

		assertThat(run()).containsExactly("grader1 failed OOM", "grader1 end 0");
	}

	@Test
	void javac_muerto_sin_saber_por_que_no_deja_un_resultado() {
		host.javacExit = 137;

		assertThatIOException().isThrownBy(this::run);
		assertThat(out.toString(UTF_8)).isEmpty();
	}

	@Test
	void si_la_salida_quedo_a_medio_escribir_las_lineas_del_corredor_van_en_la_suya() throws Exception {
		host.suite = command -> {
			// Lo que una suite escribe directo en la salida del corredor, sin salto de línea al final.
			out.writeBytes("grader1 suite b 0 ".getBytes(UTF_8));
			return new Runner.Ran(1, "");
		};

		assertThat(run()).containsSequence("grader1 suite a 1 -", "grader1 suite b 1 -", "grader1 end 2")
				.endsWith("grader1 end 2");
	}

	@Test
	void una_suite_sin_pruebas_no_sale_como_aprobada_ni_se_le_puede_enganchar_un_agente() throws Exception {
		run();

		assertThat(host.commands.subList(1, 3))
				.allSatisfy(suite -> assertThat(suite).contains("--fail-if-no-tests", "-XX:+DisableAttachMechanism"));
	}

	@Test
	void fuera_de_un_contenedor_no_arma_ni_corre_nada() throws Exception {
		Runner fake = new Runner(work, junit.toString(), 64, host, new PrintStream(out, true, UTF_8),
				new PrintStream(log, true, UTF_8));

		// Con un sistema de mentira: si la guarda faltara, acá no hay procesos que matar.
		assertThat(Runner.start(() -> false, () -> fake, input.resolve("grader.plan"))).isEqualTo(64);
		assertThat(host.commands).isEmpty();
		assertThat(out.size()).isZero();

		assertThat(Runner.start(() -> true, () -> fake, input.resolve("grader.plan"))).isZero();
		assertThat(host.commands).hasSize(3);
	}

	@Test
	void una_clase_del_alumno_que_tapa_un_nombre_de_las_pruebas_no_corre_nada() throws Exception {
		write("src/Math.java", "public class Math { public static int abs(int n) { return n; } }");
		write("CalculadoraTest.java", "class CalculadoraTest { int uno() { return Math.abs(1); } }");
		host.compiles = true;

		assertThat(run()).containsExactly("grader1 failed SHADOWS_TEST_NAME Math", "grader1 end 0");

		assertThat(host.commands).hasSize(1);
		assertThat(log.toString(UTF_8)).contains("Math tapa en las pruebas");
	}

	/** Va en la imagen sin las dependencias del worker: solo el JDK. */
	@Test
	void si_no_le_sacan_las_pruebas_sale_con_el_codigo_de_la_maquina() throws Exception {
		Runner fake = new Runner(work, junit.toString(), 64, new Runner.Host() {
			@Override
			public Runner.Ran run(List<String> command, Path directory, Duration timeout)
					throws IOException, InterruptedException {
				return host.run(command, directory, timeout);
			}

			@Override
			public long oomKills() throws IOException {
				return 0;
			}

			@Override
			public void awaitRemoval(List<Path> files) throws IOException {
				throw new IOException("siguen ahí");
			}
		}, new PrintStream(out, true, UTF_8), new PrintStream(log, true, UTF_8));

		assertThat(Runner.start(() -> true, () -> fake, input.resolve("grader.plan"))).isEqualTo(70);
		assertThat(host.commands).as("solo javac").hasSize(1);
	}

	@Test
	void sin_la_consola_de_junit_no_se_compila_nada() {
		Runner broken = new Runner(work, dir.resolve("no-esta.jar").toString(), 64, host,
				new PrintStream(out, true, UTF_8), new PrintStream(log, true, UTF_8));

		assertThatIOException().isThrownBy(() -> broken.run(input.resolve("grader.plan")));
		assertThat(host.commands).isEmpty();
		assertThat(out.toString(UTF_8)).isEmpty();
	}

	@Test
	void un_proyecto_que_no_entra_en_el_corredor_se_dice() throws Exception {
		for (Error error : List.of(new StackOverflowError(), new OutOfMemoryError())) {
			out.reset();
			host.javacError = error;

			assertThat(run()).containsExactly("grader1 failed CLASSES_TOO_LARGE", "grader1 end 0");
		}
	}

	@Test
	void detras_de_una_suite_entera_va_su_constancia() throws Exception {
		String summary = String.join("\n", List.of("containers found", "containers skipped", "containers started",
				"containers aborted", "containers successful", "containers failed", "tests found", "tests skipped",
				"tests started", "tests aborted", "tests successful", "tests failed").stream()
				.map(row -> "[ 0 " + row + " ]").toList());
		host.suite = command -> new Runner.Ran(0,
				command.contains("--select-class=CalculadoraTest") ? summary : "sin resumen");

		assertThat(run()).containsExactly("grader1 compiled", "grader1 suite a 0 -", "grader1 whole a",
				"grader1 suite b 0 -", "grader1 end 2");
	}

	@Test
	void quedarse_sin_hilos_es_de_la_maquina() {
		host.javacError = new OutOfMemoryError(
				"unable to create native thread: possibly out of memory or process/resource limits reached");

		assertThatThrownBy(this::run).isSameAs(host.javacError);
		// Sin ninguna línea: el corredor sale con 1 sin "compiled", y el worker no manda resultado.
		assertThat(out.toString(UTF_8)).isEmpty();
	}

	@Test
	void el_corredor_no_usa_nada_de_afuera_del_jdk() throws IOException {
		try (var files = Files.list(Path.of("src/main/java/com/aulaquest/grader/runner"))) {
			for (Path file : files.toList()) {
				assertThat(Files.readAllLines(file)).filteredOn(line -> line.startsWith("import "))
						.isNotEmpty().allMatch(line -> line.matches(
								"import (static )?(java\\.|javax\\.tools\\.|javax\\.lang\\.model\\.|com\\.sun\\.source\\.).*"), file.toString());
				assertThat(Files.readString(file)).doesNotContain("com.aulaquest.grader.worker",
						"com.aulaquest.grader.container", "com.aulaquest.grader.archive");
			}
		}
	}

	private static void report(List<String> command, String content) {
		Path reports = Path.of(command.stream().filter(word -> word.startsWith("--reports-dir="))
				.findFirst().orElseThrow().substring("--reports-dir=".length()));
		try {
			Files.createDirectories(reports);
			Files.writeString(reports.resolve(Runner.REPORT), content);
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private final class Fake implements Runner.Host {

		int javacExit;
		int javacKills;
		Error javacError;
		/** Compila de verdad, en este proceso: no ejecuta nada de lo compilado. */
		boolean compiles;
		String javacOutput = "";
		List<String> compiled = List.of("Calculadora.class");
		int compiledBytes;
		Function<List<String>, Runner.Ran> suite = command -> new Runner.Ran(0, "");

		final List<List<String>> commands = new ArrayList<>();
		final List<Path> directories = new ArrayList<>();
		final List<Duration> timeouts = new ArrayList<>();
		final List<Long> filesInCurrent = new ArrayList<>();
		final List<String> saidAtEachSuite = new ArrayList<>();
		List<String> arguments;
		List<Path> awaited = List.of();
		int commandsWhenAwaited;
		String saidWhenAwaited;

		@Override
		public Runner.Ran run(List<String> command, Path directory, Duration timeout) throws IOException {
			if (javacError != null && command.getFirst().endsWith("javac")) {
				throw javacError;
			}
			commands.add(command);
			directories.add(directory);
			timeouts.add(timeout);
			if (command.getFirst().endsWith("javac")) {
				arguments = Files.readAllLines(Path.of(command.getLast().substring(1)));
				if (compiles) {
					Path build = Files.createDirectories(work.resolve("build"));
					List<String> real = new ArrayList<>(List.of("-d", build.toString()));
					sources().forEach(source -> real.add(source.toString()));
					int exit = ToolProvider.getSystemJavaCompiler().run(null, null, null, real.toArray(String[]::new));
					return new Runner.Ran(exit, "");
				}
				for (String name : compiled) {
					Path file = work.resolve("build").resolve(name);
					Files.createDirectories(file.getParent());
					Files.write(file, compiledBytes == 0 ? "clase".getBytes(UTF_8) : new byte[compiledBytes]);
				}
				killed += javacKills;
				return new Runner.Ran(javacExit, javacOutput);
			}
			try (var files = Files.list(directory)) {
				filesInCurrent.add(files.count());
			}
			saidAtEachSuite.add(out.toString(UTF_8).strip());
			return suite.apply(command);
		}

		List<Path> sources() {
			return arguments.stream().filter(line -> line.endsWith(".java\""))
					.map(line -> Path.of(line.substring(1, line.length() - 1).replace("\\\\", "\\"))).toList();
		}

		long killed;

		@Override
		public long oomKills() {
			return killed;
		}

		@Override
		public void awaitRemoval(List<Path> files) {
			awaited = files;
			commandsWhenAwaited = commands.size();
			saidWhenAwaited = out.toString(UTF_8);
		}
	}
}
