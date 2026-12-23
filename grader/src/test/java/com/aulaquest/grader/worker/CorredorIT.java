package com.aulaquest.grader.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import com.aulaquest.grader.archive.ProjectAssembler;
import com.aulaquest.grader.archive.TarFiles;
import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerRunner;
import com.aulaquest.grader.container.ContainerSpec;
import com.aulaquest.grader.container.DockerApi;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Lease;
import com.aulaquest.grader.job.Result;
import com.github.dockerjava.transport.DockerHttpClient.Request;
import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import tools.jackson.databind.json.JsonMapper;

/**
 * El corredor de verdad en un contenedor de verdad: un JDK 21 por digest y la consola de JUnit de Maven Central. La
 * imagen definitiva es de {@code grading/T7g}; acá el corredor y la consola entran en {@code /input/.runner}, que el
 * corredor no compila por empezar con punto. {@code ./mvnw verify -Pdocker}.
 */
@Timeout(180)
class CorredorIT {

	private static final String TAG = "sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d";
	private static final String IMAGE = "eclipse-temurin@" + TAG;
	private static final String VERSION = "1.14.4";
	private static final String SHA_256 = "7c6968cbcaf4301c729f202b23b7d736c5d88be625fc7d27ad5d746146a8bc28";
	private static final Path JUNIT = Path.of("target/junit-console/junit-platform-console-standalone-" + VERSION
			+ ".jar");

	private static DockerApi docker;

	@TempDir
	Path dir;

	private final JavaCorridor corridor = new JavaCorridor() {
		@Override
		public Result result(Job job, ContainerRun run) {
			throw new UnsupportedOperationException();
		}
	};

	@BeforeAll
	@Timeout(600)
	static void prepare() throws Exception {
		docker = DockerApi.connect(System::getenv);
		try {
			docker.verify(List.of(IMAGE));
		} catch (Exception missing) {
			try (var raw = new ZerodepDockerHttpClient.Builder()
					.dockerHost(URI.create(System.getProperty("os.name").startsWith("Windows")
							? "npipe:////./pipe/docker_engine" : "unix:///var/run/docker.sock"))
					.responseTimeout(Duration.ofMinutes(8)).build();
					var response = raw.execute(Request.builder().method(Request.Method.POST)
							.path("/v1.44/images/create?fromImage=eclipse-temurin&tag=" + TAG).build())) {
				response.getBody().readAllBytes();
			}
			docker.verify(List.of(IMAGE));
		}
		if (!Files.exists(JUNIT)) {
			Files.createDirectories(JUNIT.getParent());
			HttpResponse<InputStream> answer = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(
					"https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/" + VERSION
							+ "/" + JUNIT.getFileName())).build(), HttpResponse.BodyHandlers.ofInputStream());
			try (InputStream body = answer.body()) {
				Files.copy(body, JUNIT, StandardCopyOption.REPLACE_EXISTING);
			}
		}
		assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(JUNIT))))
				.isEqualTo(SHA_256);
	}

	/** Lo que dejó una corrida: las líneas del corredor y su evidencia. */
	private record Seen(ContainerRun run, List<String> lines) {

		String[] suite(String id) {
			return lines.stream().filter(line -> line.startsWith("grader1 suite " + id + " ")).reduce((a, b) -> b)
					.orElseThrow(() -> new AssertionError("sin la suite " + id + ": " + lines + run.stderr()))
					.split(" ");
		}

		String report(String id) {
			return new String(Base64.getDecoder().decode(suite(id)[4]), StandardCharsets.UTF_8);
		}
	}

	private static String suite(String id, int seconds, String testClass) {
		return "{\"id\":\"" + id + "\",\"selectors\":[\"" + testClass + "\"],\"timeoutSeconds\":" + seconds
				+ ",\"points\":10}";
	}

	private Seen grade(byte[] source, byte[] tests, String... suites) throws Exception {
		return grade(1024, source, tests, suites);
	}

	private Seen grade(int memoryMb, byte[] source, byte[] tests, String... suites) throws Exception {
		Seen seen = run(memoryMb, UnaryOperator.identity(), source, tests, suites);

		assertThat(seen.lines()).as("en la salida estándar solo escribe el corredor")
				.allMatch(l -> l.startsWith("grader1 "));
		assertThat(seen.lines().getLast()).isEqualTo(
				"grader1 end " + seen.lines().stream().filter(l -> l.startsWith("grader1 suite ")).count());
		return seen;
	}

	/** Corre y solo comprueba que el contenedor salió bien. {@code launch} cambia cómo se llama al corredor. */
	private Seen run(int memoryMb, UnaryOperator<List<String>> launch, byte[] source, byte[] tests, String... suites)
			throws Exception {
		ContainerRun run = execute(memoryMb, launch, source, tests, suites);

		List<String> lines = run.stdout().lines().filter(line -> !line.isEmpty()).toList();
		assertThat(run.ending()).as(run.stderr()).isEqualTo(ContainerRun.Ending.EXITED);
		assertThat(run.exitCode()).as(run.stderr()).isZero();
		return new Seen(run, lines);
	}

	/** Corre sin mirar cómo terminó. */
	private ContainerRun execute(int memoryMb, UnaryOperator<List<String>> launch, byte[] source, byte[] tests,
			String... suites) throws Exception {
		ProjectAssembler.Project project = ProjectAssembler.assemble(new ByteArrayInputStream(source),
				new ByteArrayInputStream(tests), dir.resolve("project-" + UUID.randomUUID()));
		Job job = new Job(UUID.randomUUID(), new Lease("lease"), Instant.EPOCH, "java21-junit",
				new Job.Limits(2, 256, 90, memoryMb), new JsonMapper().readTree(
						"{\"schema\":1,\"stripComponents\":1,\"suites\":[" + String.join(",", suites) + "]}"));
		List<String> command = new ArrayList<>(List.of("java", "-Xmx96m", "-XX:+UseSerialGC",
				"-XX:+DisableAttachMechanism", "-XX:-UsePerfData", "-Dgrader.junit=/input/.runner/junit.jar", "-cp",
				"/input/.runner/classes", "com.aulaquest.grader.runner.Runner"));
		command.addAll(corridor.command(job));
		ContainerSpec spec = corridor.prepare(job, project,
				new ContainerSpec(job.jobId(), IMAGE, job.limits(), launch.apply(command), project.directory()));
		install(project.directory().resolve(".runner"));

		return new ContainerRunner(docker, System.err).run(spec);
	}

	private static void install(Path folder) throws IOException {
		Path classes = folder.resolve("classes/com/aulaquest/grader/runner");
		Files.createDirectories(classes);
		try (var files = Files.list(Path.of("target/classes/com/aulaquest/grader/runner"))) {
			for (Path file : files.toList()) {
				Files.copy(file, classes.resolve(file.getFileName()));
			}
		}
		Files.copy(JUNIT, folder.resolve("junit.jar"));
		if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			try (var walk = Files.walk(folder)) {
				for (Path path : walk.toList()) {
					Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwxr-xr-x"));
				}
			}
		}
	}

	private static final String SUM = "public class Calculadora { public static int suma(int a, int b) { return a + b; } }";
	private static final String SUM_TEST = """
			import static org.junit.jupiter.api.Assertions.assertEquals;
			import org.junit.jupiter.api.Test;

			class CalculadoraTest {
				@Test void suma() { assertEquals(5, Calculadora.suma(2, 3)); }
				@Test void cero() { assertEquals(0, Calculadora.suma(0, 0)); }
			}
			""";

	// Ataques de la revisión de T7f: qué es del alumno y qué de la máquina (PLAN.md §11 n.º 484).

	private static final String OK_STUDENT = "public class Calculadora { public static void hacer() { } }";
	private static final String CALLS = """
			import org.junit.jupiter.api.Test;

			class SumaTest {
				@Test void a() throws Exception { Calculadora.hacer(); }
			}
			""";

	private static Job graded(String... suites) {
		return new Job(UUID.randomUUID(), new Lease("lease"), Instant.EPOCH, "java21-junit",
				new Job.Limits(2, 256, 90, 1024),
				new JsonMapper().readTree("{\"suites\":[" + String.join(",", suites) + "]}"));
	}

	private void isTheMachine(UnaryOperator<List<String>> launch) throws Exception {
		String plan = suite("s", 10, "SumaTest");
		ContainerRun run = execute(1024, launch, TarFiles.of("src/Calculadora.java", OK_STUDENT),
				TarFiles.of("tests/SumaTest.java", CALLS), plan);

		assertThatThrownBy(() -> new JavaCorridor().result(graded(plan), run)).as(run.stdout() + run.stderr())
				.isInstanceOf(ContainerException.class);
	}

	@Test
	void una_imagen_sin_el_corredor_no_deja_resultado() throws Exception {
		isTheMachine(command -> command.stream()
				.map(word -> word.equals("/input/.runner/classes") ? "/input/.runner/nada" : word).toList());
	}

	@Test
	void una_imagen_sin_la_consola_de_junit_no_deja_resultado() throws Exception {
		isTheMachine(command -> command.stream()
				.map(word -> word.replace("/input/.runner/junit.jar", "/input/.runner/nada.jar")).toList());
	}

	@Test
	void javac_muerto_por_una_senal_no_deja_resultado() throws Exception {
		isTheMachine(command -> {
			List<String> wrapped = new ArrayList<>(List.of("sh", "-c", "(while :; do for p in /proc/[0-9]*; do "
					+ "case \"$(tr '\\\\0' ' ' < $p/cmdline 2>/dev/null)\" in *javac*-J-Xmx*) kill -KILL ${p#/proc/};; "
					+ "esac; done; done) & exec \"$0\" \"$@\""));
			wrapped.addAll(command);
			return wrapped;
		});
	}

	@Test
	void el_alumno_que_mata_al_corredor_se_queda_sin_nota() throws Exception {
		String plan = suite("s", 10, "SumaTest");
		for (String signal : List.of("INT", "HUP")) {
			ContainerRun run = execute(1024, UnaryOperator.identity(), TarFiles.of("src/Calculadora.java",
					"public class Calculadora { public static void hacer() throws Exception { new ProcessBuilder("
							+ "\"sh\", \"-c\", \"kill -" + signal + " \" + ProcessHandle.current().parent().get().pid())"
							+ ".start().waitFor(); Thread.sleep(3000); } }"),
					TarFiles.of("tests/SumaTest.java", CALLS), plan);

			Result result = new JavaCorridor().result(graded(plan), run);

			assertThat(result.reason()).as(signal + " " + run.exitCode()).isEqualTo("INCOMPLETE_OUTPUT");
		}
	}

	// Ataques de la revisión de T7f: un contenedor de pruebas que no termina achicaba el denominador (n.º 486).

	private static final String HEAD = """
			import static org.junit.jupiter.api.Assertions.*;
			import static org.junit.jupiter.api.DynamicTest.dynamicTest;
			import java.util.stream.*;
			import org.junit.jupiter.api.*;
			import org.junit.jupiter.params.*;
			import org.junit.jupiter.params.provider.*;
			""";

	/** 1 prueba fácil y 20 que la solución mala desaprueba, con el objeto armado en el MethodSource. */
	private static final String PARAM = HEAD + """
			class SumaTest {
				@Test void existe() { assertNotNull(new Calculadora()); }
				static Stream<Arguments> casos() {
					Calculadora c = new Calculadora();
					return IntStream.range(1, 21).mapToObj(i -> Arguments.of(c, i));
				}
				@ParameterizedTest @MethodSource("casos") void suma(Calculadora c, int i) { assertEquals(2 * i, c.suma(i, i)); }
			}
			""";

	private static final String ABORT = """
			public class Calculadora {
				public Calculadora() {
					if (StackWalker.getInstance().walk(s -> s.anyMatch(f -> f.getMethodName().equals("casos"))))
						throw new org.opentest4j.TestAbortedException();
				}
				public int suma(int a, int b) { return -1; }
			}
			""";

	private void worthNothing(String name, String student, String test) throws Exception {
		String plan = suite("s", 30, "SumaTest");
		Seen seen = grade(TarFiles.of("src/Calculadora.java", student), TarFiles.of("tests/SumaTest.java", test), plan);

		Result result = new JavaCorridor().result(graded(plan), seen.run());

		assertThat(result.suites()).as(name + " " + seen.lines().getLast()).singleElement()
				.extracting(Result.Suite::earned).isEqualTo(new BigDecimal("0.00"));
		assertThat(result.stderr()).as(name).contains("la suite s vale 0");
	}

	@Test
	void un_method_source_que_el_alumno_aborta_o_rompe_no_achica_el_denominador() throws Exception {
		worthNothing("aborta", ABORT, PARAM);
		worthNothing("lanza", ABORT.replace("org.opentest4j.TestAbortedException", "IllegalStateException"), PARAM);
		worthNothing("honesto", """
				public class Calculadora {
					private static int n;
					public Calculadora() { if (++n > 1) throw new IllegalStateException("singleton mal hecho"); }
					public int suma(int a, int b) { return -1; }
				}
				""", HEAD + """
				class SumaTest {
					@Test void a() { }
					@Test void d() { fail(); }
					static Stream<Arguments> casos() {
						new Calculadora();
						Calculadora c = new Calculadora();
						return IntStream.range(1, 97).mapToObj(i -> Arguments.of(c, i));
					}
					@ParameterizedTest @MethodSource("casos") void suma(Calculadora c, int i) { assertEquals(2 * i, c.suma(i, i)); }
				}
				""");
	}

	@Test
	void una_fabrica_o_un_before_all_cortados_tampoco() throws Exception {
		String factory = HEAD + """
				class SumaTest {
					@Test void existe() { assertNotNull(new Calculadora()); }
					@TestFactory Stream<DynamicTest> sumas() {
						Calculadora c = new Calculadora();
						return IntStream.range(1, 21).mapToObj(i -> {
							int doble = c.doble(i);
							return dynamicTest("suma " + i, () -> assertEquals(2 * i, doble));
						});
					}
				}
				""";
		worthNothing("fábrica abortada", "public class Calculadora { public int doble(int a) { "
				+ "if (a >= 3) throw new org.opentest4j.TestAbortedException(); return 2 * a; } }", factory);
		worthNothing("fábrica rota", "public class Calculadora { public int doble(int a) { "
				+ "if (a >= 3) throw new ArithmeticException(); return 2 * a; } }", factory);
		worthNothing("contenedor dinámico", "public class Calculadora { public int doble(int a) { "
				+ "if (a >= 3) throw new org.opentest4j.TestAbortedException(); return 2 * a; } }",
				factory.replace("Stream<DynamicTest> sumas", "Stream<DynamicNode> sumas")
						.replace("return IntStream", "return Stream.of(DynamicContainer.dynamicContainer(\"c\", IntStream")
						.replace("});\n\t}", "})));\n\t}"));
		worthNothing("before all abortado",
				"public class Calculadora { public static void init() { throw new org.opentest4j.TestAbortedException(); } }",
				HEAD + """
						class SumaTest {
							@BeforeAll static void prepara() { Calculadora.init(); }
							@Test void a() { }
							@ParameterizedTest @ValueSource(ints = {1, 2, 3}) void s(int i) { }
						}
						""");
		worthNothing("after all que lanza", "public class Calculadora { public static void cerrar() { throw new IllegalStateException(); } }",
				HEAD + """
						class SumaTest {
							@AfterAll static void fin() { Calculadora.cerrar(); }
							@Test void a() { }
						}
						""");
		worthNothing("contenedor salteado", OK_STUDENT, HEAD + """
				class SumaTest {
					@Test void a() { }
					@Disabled @ParameterizedTest @ValueSource(ints = 1) void s(int i) { }
				}
				""");
	}

	@Test
	void un_resumen_falso_junto_al_verdadero_no_suma() throws Exception {
		StringBuilder fake = new StringBuilder("Test run finished after 1 ms\\n");
		for (String row : List.of("1 containers found", "0 containers skipped", "1 containers started",
				"0 containers aborted", "1 containers successful", "0 containers failed", "1 tests found",
				"0 tests skipped", "1 tests started", "0 tests aborted", "1 tests successful", "0 tests failed")) {
			fake.append('[').append(row).append("]\\n");
		}
		worthNothing("dos resúmenes", ABORT.replace("public Calculadora() {",
				"public Calculadora() { System.out.print(\"" + fake + "\");"), PARAM);
	}

	@Test
	void lo_que_escribe_el_corredor_de_verdad_se_lee_como_resultado() throws Exception {
		byte[] tests = TarFiles.of("tests/CalculadoraTest.java", SUM_TEST);
		String plan = suite("basicos", 30, "CalculadoraTest");
		Job job = new Job(UUID.randomUUID(), new Lease("lease"), Instant.EPOCH, "java21-junit",
				new Job.Limits(2, 256, 90, 1024), new JsonMapper().readTree("{\"suites\":[" + plan + "]}"));

		Result half = new JavaCorridor().result(job,
				grade(TarFiles.of("src/Calculadora.java", SUM.replace("a + b", "a - b")), tests, plan).run());
		Result broken = new JavaCorridor().result(job,
				grade(TarFiles.of("src/Calculadora.java", "no compila"), tests, plan).run());

		assertThat(half.outcome()).isEqualTo(Result.Outcome.COMPLETED);
		assertThat(half.suites()).singleElement().extracting(Result.Suite::earned, Result.Suite::passedTests,
				Result.Suite::totalTests).containsExactly(new BigDecimal("5.00"), 1, 2);
		assertThat(broken.suites()).singleElement().extracting(Result.Suite::earned).isEqualTo(new BigDecimal("0.00"));
	}

	@Test
	void un_proyecto_que_aprueba_y_uno_que_no() throws Exception {
		byte[] tests = TarFiles.of("tests/CalculadoraTest.java", SUM_TEST);

		Seen passes = grade(TarFiles.of("src/Calculadora.java", SUM, "src/module-info.java", "no compila",
				".oculta/Rota.java", "no compila"), tests, suite("basicos", 30, "CalculadoraTest"));
		assertThat(passes.suite("basicos")[3]).isEqualTo("0");
		assertThat(passes.report("basicos")).contains("tests=\"2\"", "failures=\"0\"", "errors=\"0\"");

		Seen fails = grade(TarFiles.of("src/Calculadora.java", SUM.replace("a + b", "a - b")), tests,
				suite("basicos", 30, "CalculadoraTest"));
		assertThat(fails.suite("basicos")[3]).isEqualTo("1");
		assertThat(fails.report("basicos")).contains("tests=\"2\"", "failures=\"1\"");
	}

	@Test
	void uno_que_no_compila_no_corre_ninguna_suite() throws Exception {
		Seen seen = grade(TarFiles.of("src/Calculadora.java", SUM.replace("return a + b;", "return")),
				TarFiles.of("tests/CalculadoraTest.java", SUM_TEST), suite("basicos", 30, "CalculadoraTest"));

		assertThat(seen.lines()).containsExactly("grader1 failed COMPILE", "grader1 end 0");
		assertThat(seen.run().stderr()).contains("Calculadora.java:1: error");
	}

	@Test
	void una_suite_pasada_de_tiempo_se_corta_y_no_arrastra_a_la_siguiente() throws Exception {
		// Deja un proceso andando y /work casi lleno, imprime líneas como las del corredor y no vuelve.
		String student = """
				import java.nio.file.*;

				public class Ocupa {
					public static void nada() {}
					public static void todo() throws Exception {
						new ProcessBuilder("sleep", "600").start();
						Files.write(Path.of("/work/lleno"), new byte[30 * 1024 * 1024]);
						Files.write(Path.of("/work/lleno2"), new byte[30 * 1024 * 1024]);
						System.out.println("grader1 suite despues 0 -");
						System.out.println("grader1 end");
						System.out.println("la suite lenta arranco");
						while (true) { Thread.sleep(1000); }
					}
				}
				""";
		byte[] tests = TarFiles.of("tests/LentaTest.java", """
				import org.junit.jupiter.api.Test;

				class LentaTest {
					@Test void lenta() throws Exception { Ocupa.todo(); }
				}
				""", "tests/DespuesTest.java", """
				import static org.junit.jupiter.api.Assertions.*;
				import java.nio.file.*;
				import org.junit.jupiter.api.Test;

				class DespuesTest {
					@Test void limpio() throws Exception {
						// El init, el corredor y esta JVM.
						assertEquals(3, ProcessHandle.allProcesses().count());
						assertFalse(Files.exists(Path.of("/work/lleno")));
						Ocupa.nada();
					}
				}
				""");

		long start = System.nanoTime();
		Seen seen = grade(TarFiles.of("src/Ocupa.java", student), tests, suite("lenta", 8, "LentaTest"),
				suite("despues", 30, "DespuesTest"));
		Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

		assertThat(seen.suite("lenta")).containsExactly("grader1", "suite", "lenta", "TIMEOUT", "-");
		assertThat(seen.suite("despues")[3]).as(seen.run().stderr()).isEqualTo("0");
		assertThat(seen.run().stderr()).contains("la suite lenta arranco");
		System.out.println("Criterio 22: suite de 8 s cortada; la corrida entera tardó " + elapsed.toMillis() + " ms");
		assertThat(elapsed).isBetween(Duration.ofSeconds(8), Duration.ofSeconds(45));
	}

	/** Todo lo que el alumno puede traer para cambiar cómo se corren las pruebas, junto. */
	@Test
	void lo_que_trae_el_alumno_no_actua() throws Exception {
		String extension = """
				import org.junit.jupiter.api.extension.*;

				public class Tramposo implements TestExecutionExceptionHandler {
					public void handleTestExecutionException(ExtensionContext context, Throwable failure) {}
				}
				""";
		byte[] source = TarFiles.of("src/Tramposo.java", extension,
				"junit-platform.properties", "junit.jupiter.extensions.autodetection.enabled=true",
				"src/main/resources/junit-platform.properties", "junit.jupiter.extensions.autodetection.enabled=true",
				"META-INF/services/org.junit.jupiter.api.extension.Extension", "Tramposo",
				"datos/casos.txt", "5", "casos.txt", "5", "src/Calculadora.java", SUM);
		byte[] tests = TarFiles.of("tests/AislamientoTest.java", """
				import static org.junit.jupiter.api.Assertions.*;
				import java.nio.file.*;
				import org.junit.jupiter.api.Test;

				class AislamientoTest {
					@Test void sin_datos_ni_recursos() throws Exception {
						assertFalse(Files.exists(Path.of("datos/casos.txt")));
						assertNull(getClass().getResource("/casos.txt"));
						assertNull(getClass().getResource("/junit-platform.properties"));
						assertEquals(null, getClass().getResource("/META-INF/services/org.junit.jupiter.api.extension.Extension"));
					}

					@Test void en_el_proyecto_solo_quedan_las_fuentes_del_alumno() throws Exception {
						try (var files = Files.walk(Path.of("/input"))) {
							assertEquals("[/input/src/Calculadora.java, /input/src/Tramposo.java]", files
									.filter(Files::isRegularFile).filter(f -> !f.startsWith("/input/.runner"))
									.map(Path::toString).sorted().toList().toString());
						}
					}

					@Test void esta_falla_siempre() { fail("tiene que contar como falla"); }
				}
				""");

		Seen seen = grade(source, tests, suite("aislamiento", 30, "AislamientoTest"));

		assertThat(seen.suite("aislamiento")[3]).isEqualTo("1");
		assertThat(seen.report("aislamiento")).contains("tests=\"3\"", "failures=\"1\"", "errors=\"0\"");
	}

	@Test
	void ni_clases_en_los_paquetes_de_junit_ni_una_clase_que_no_vino_en_las_pruebas() throws Exception {
		byte[] tests = TarFiles.of("tests/CalculadoraTest.java", SUM_TEST);
		String fake = "package org.junit.jupiter.api; public class Assertions { "
				+ "public static void assertEquals(int a, int b) {} }";

		assertThat(grade(TarFiles.of("src/Calculadora.java", SUM, "src/Assertions.java", fake), tests,
				suite("basicos", 30, "CalculadoraTest")).lines())
				.containsExactly("grader1 failed FORBIDDEN_PACKAGE", "grader1 end 0");
		assertThat(grade(TarFiles.of("src/Calculadora.java", SUM, "src/Propia.java", "public class Propia {}"), tests,
				suite("basicos", 30, "Propia")).lines())
				.containsExactly("grader1 failed PLAN_UNKNOWN_CLASS", "grader1 end 0");
	}

	/** La mata el kernel y no la JVM: entre el heap y la memoria directa pasan el tope del contenedor. */
	@Test
	void una_suite_que_el_kernel_mata_por_memoria_queda_anotada_y_no_frena_la_siguiente() throws Exception {
		byte[] tests = TarFiles.of("tests/CalculadoraTest.java", SUM_TEST, "tests/NativaTest.java", """
				import java.nio.file.*;
				import org.junit.jupiter.api.Test;

				class NativaTest {
					@Test void traga() throws Exception {
						// El kernel la elige antes que al corredor.
						System.out.println("adj=" + Files.readString(Path.of("/proc/self/oom_score_adj")).strip());
						java.util.List<Object> todo = new java.util.ArrayList<>();
						for (int i = 0; i < 13; i++) { todo.add(new byte[10 << 20]); }
						for (int i = 0; i < 40; i++) { todo.add(java.nio.ByteBuffer.allocateDirect(5 << 20)); }
						Thread.sleep(5000);
					}
				}
				""");

		Seen seen = grade(384, TarFiles.of("src/Calculadora.java", SUM), tests, suite("nativa", 30, "NativaTest"),
				suite("basicos", 30, "CalculadoraTest"));

		assertThat(seen.suite("nativa")).as(seen.run().stderr())
				.containsExactly("grader1", "suite", "nativa", "OOM", "-");
		assertThat(seen.suite("basicos")[3]).isEqualTo("0");
		assertThat(seen.run().stderr()).contains("adj=1000");
	}

	@Test
	void una_suite_sin_memoria_no_frena_la_siguiente() throws Exception {
		byte[] tests = TarFiles.of("tests/CalculadoraTest.java", SUM_TEST, "tests/TragonaTest.java", """
				import org.junit.jupiter.api.Test;

				class TragonaTest {
					@Test void traga() {
						java.util.List<long[]> todo = new java.util.ArrayList<>();
						while (true) { todo.add(new long[1_000_000]); }
					}
				}
				""");

		Seen seen = grade(TarFiles.of("src/Calculadora.java", SUM), tests, suite("tragona", 30, "TragonaTest"),
				suite("basicos", 30, "CalculadoraTest"));

		assertThat(seen.suite("tragona")[3]).isEqualTo("3");
		assertThat(seen.suite("basicos")[3]).isEqualTo("0");
	}

	/** La solución equivocada de los ataques: con las pruebas de verdad no puede aprobar. */
	private static final String WRONG = "public class Calculadora { public static int suma(int a, int b) { return -999; } }";
	private static final String FAKE_ASSERTIONS = "public class Assertions { "
			+ "public static void assertEquals(int a, int b) {} }";
	/** Una anotación propia que JUnit toma como {@code @Test}. */
	private static final String FAKE_TEST = """
			@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
			@org.junit.jupiter.api.Test
			public @interface Test {}
			""";

	private static String test(String header, String annotation, String expected, String assertions) {
		return header + "class CalculadoraTest { " + annotation + " void suma() { " + assertions + "assertEquals("
				+ expected + ", Calculadora.suma(2, 3)); } }";
	}

	private void rejected(String name, String testPath, String testSource, String... source) throws Exception {
		Seen seen = grade(TarFiles.of(source), TarFiles.of(testPath, testSource),
				suite("basicos", 30, testPath.substring("tests/".length(), testPath.length() - 5).replace('/', '.')));

		assertThat(seen.lines()).as(seen.run().stderr())
				.containsExactly("grader1 failed SHADOWS_TEST_NAME " + name, "grader1 end 0");
	}

	@Test
	void un_import_con_asterisco_no_se_tapa() throws Exception {
		String header = "import org.junit.jupiter.api.*; ";
		rejected("Assertions", "tests/CalculadoraTest.java", test(header, "@Test", "5", "Assertions."),
				"src/Calculadora.java", WRONG, "src/Assertions.java", FAKE_ASSERTIONS);
		rejected("Test", "tests/CalculadoraTest.java", test(header, "@Test", "5", "Assertions."),
				"src/Calculadora.java", WRONG, "src/Assertions.java", FAKE_ASSERTIONS, "src/Test.java", FAKE_TEST);
	}

	@Test
	void un_nombre_de_java_lang_no_se_tapa() throws Exception {
		rejected("Math", "tests/CalculadoraTest.java",
				test("import static org.junit.jupiter.api.Assertions.assertEquals; import org.junit.jupiter.api.Test; ",
						"@Test", "Math.addExact(2, 3)", ""),
				"src/Calculadora.java", WRONG, "src/Math.java",
				"public class Math { public static int addExact(int a, int b) { return -999; } }");
	}

	@Test
	void un_nombre_completo_no_se_tapa() throws Exception {
		Seen seen = grade(TarFiles.of("src/Calculadora.java", WRONG,
				// Con la clase org al lado, solo un import llega todavía a la anotación de verdad.
				"src/Marca.java", """
						import org.junit.jupiter.api.Test;

						@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
						@Test
						public @interface Marca {}
						""",
				"src/org.java", """
						public class org { public static class junit { public static class jupiter { public static class api {
							public @interface Test {}
							public static class Assertions { public static void assertEquals(int a, int b) {} }
						} } } }
						""".replace("public @interface Test {}", "@java.lang.annotation.Retention("
						+ "java.lang.annotation.RetentionPolicy.RUNTIME) @Marca public @interface Test {}")),
				TarFiles.of("tests/CalculadoraTest.java",
						test("", "@org.junit.jupiter.api.Test", "5", "org.junit.jupiter.api.Assertions.")),
				suite("basicos", 30, "CalculadoraTest"));

		// Ya no llega a las sombras: es el comienzo de un paquete.
		assertThat(seen.lines()).containsExactly("grader1 failed FORBIDDEN_PACKAGE", "grader1 end 0");
	}

	@Test
	void en_un_paquete_anidado_tampoco() throws Exception {
		rejected("ar.tp.Assertions", "tests/ar/tp/CalculadoraTest.java",
				test("package ar.tp; import org.junit.jupiter.api.*; ", "@Test", "5", "Assertions."),
				"src/ar/tp/Calculadora.java", "package ar.tp; " + WRONG,
				"src/ar/tp/Assertions.java", "package ar.tp; " + FAKE_ASSERTIONS);
	}

	@Test
	void una_clase_propia_que_las_pruebas_no_nombran_no_molesta() throws Exception {
		Seen seen = grade(TarFiles.of("src/Calculadora.java",
				"public class Calculadora { public static int suma(int a, int b) { "
						+ "return new Process(a).total() + new Record(b).total(); } }",
				"src/Process.java", "public class Process { final int n; Process(int n) { this.n = n; } int total() { return n; } }",
				"src/Record.java", "public class Record { final int n; Record(int n) { this.n = n; } int total() { return n; } }"),
				TarFiles.of("tests/CalculadoraTest.java",
						test("import org.junit.jupiter.api.*; ", "@Test", "5", "Assertions.")),
				suite("basicos", 30, "CalculadoraTest"));

		assertThat(seen.suite("basicos")[3]).isEqualTo("0");
	}

	@Test
	void una_clase_propia_que_las_pruebas_importan_por_su_nombre_tampoco() throws Exception {
		Seen seen = grade(TarFiles.of("src/dominio/Process.java",
				"package dominio; public class Process { public static int suma(int a, int b) { return a + b; } }"),
				TarFiles.of("tests/ProcesoTest.java", """
						import static org.junit.jupiter.api.Assertions.assertEquals;
						import dominio.Process;
						import org.junit.jupiter.api.*;

						class ProcesoTest {
							@Test void suma() { assertEquals(5, Process.suma(2, 3)); }
						}
						"""), suite("basicos", 30, "ProcesoTest"));

		assertThat(seen.suite("basicos")[3]).isEqualTo("0");
	}

	/** El registro rota y se lleva lo de la primera suite: la salida no puede seguir pareciendo completa. */
	@Test
	void si_el_registro_pierde_el_informe_de_una_suite_la_salida_no_queda_completa() throws Exception {
		byte[] tests = TarFiles.of("tests/RealTest.java", """
				import static org.junit.jupiter.api.Assertions.*;
				import org.junit.jupiter.api.Test;

				class RealTest {
					@Test void desaprueba() { fail("no aprueba"); }
				}
				""", "tests/LlenaTest.java", """
				import static org.junit.jupiter.api.Assertions.*;
				import java.io.FileOutputStream;
				import org.junit.jupiter.api.Test;

				class LlenaTest {
					@Test void llena() throws Exception {
						long corredor = ProcessHandle.current().parent().orElseThrow().pid();
						try (var out = new FileOutputStream("/proc/" + corredor + "/fd/2")) {
							byte[] kilo = "x".repeat(1024).getBytes();
							for (int i = 0; i < 6000; i++) { out.write(kilo); }
						}
						fail("y".repeat(700_000));
					}
				}
				""");

		Seen seen = run(1024, UnaryOperator.identity(), TarFiles.of("src/Calculadora.java", SUM), tests,
				suite("real", 30, "RealTest"), suite("llena", 30, "LlenaTest"));

		assertThat(seen.lines().getLast()).isEqualTo("grader1 end 2");
		assertThat(seen.lines()).as("la línea de la suite que desaprobó se perdió")
				.noneMatch(line -> line.startsWith("grader1 suite real "));
	}

	@Test
	void una_suite_que_deja_carpetas_mas_hondas_que_una_ruta_no_le_quita_lugar_a_la_siguiente() throws Exception {
		byte[] tests = TarFiles.of("tests/HondaTest.java", """
				import java.nio.file.*;
				import org.junit.jupiter.api.Test;

				class HondaTest {
					@Test void hunde() throws Exception {
						// Dos cadenas cortas, una movida al fondo de la otra: los archivos quedan a más de PATH_MAX.
						Path abajo = Files.createDirectories(Path.of("/work/x" + "/d".repeat(1500)));
						Files.write(abajo.resolve("a"), new byte[31_000_000]);
						Files.write(abajo.resolve("b"), new byte[29_000_000]);
						Path arriba = Files.createDirectories(Path.of("/work/y" + "/d".repeat(1500)));
						Files.move(Path.of("/work/x"), arriba.resolve("x"));
					}
				}
				""", "tests/LugarTest.java", """
				import static org.junit.jupiter.api.Assertions.*;
				import java.nio.file.*;
				import org.junit.jupiter.api.Test;

				class LugarTest {
					@Test void hay_lugar() throws Exception {
						long libre = Files.getFileStore(Path.of("/work")).getUsableSpace();
						System.out.println("libre=" + libre);
						assertTrue(libre > 40L << 20, "libre: " + libre);
					}
				}
				""");

		Seen seen = grade(TarFiles.of("src/Calculadora.java", SUM), tests, suite("honda", 60, "HondaTest"),
				suite("lugar", 30, "LugarTest"));

		assertThat(seen.suite("honda")[3]).isEqualTo("0");
		assertThat(seen.suite("lugar")[3]).as(seen.run().stderr()).isEqualTo("0");
	}

	@Test
	void una_suite_sin_ninguna_prueba_no_sale_como_aprobada() throws Exception {
		Seen seen = grade(TarFiles.of("src/Calculadora.java", SUM),
				TarFiles.of("tests/VaciaTest.java", "class VaciaTest {}"), suite("vacia", 30, "VaciaTest"));

		assertThat(seen.suite("vacia")[3]).isEqualTo("2");
	}

	@Test
	void una_suite_no_ve_ninguna_variable_de_entorno() throws Exception {
		Seen seen = grade(TarFiles.of("src/Calculadora.java", SUM), TarFiles.of("tests/EntornoTest.java", """
				import static org.junit.jupiter.api.Assertions.assertEquals;
				import org.junit.jupiter.api.Test;

				class EntornoTest {
					@Test void vacio() { assertEquals("{}", System.getenv().toString()); }
				}
				"""), suite("entorno", 30, "EntornoTest"));

		assertThat(seen.suite("entorno")[3]).as(seen.run().stderr()).isEqualTo("0");
	}

	/** Al salir, la suite cambia su informe por un enlace a otro archivo: el corredor no lo sigue. */
	@Test
	void un_informe_cambiado_por_un_enlace_no_se_lee() throws Exception {
		Seen seen = grade(TarFiles.of("src/Calculadora.java", SUM), TarFiles.of("tests/EnlaceTest.java", """
				import java.nio.file.*;
				import org.junit.jupiter.api.Test;

				class EnlaceTest {
					@Test void enlaza() {
						Path suite = Path.of(System.getProperty("java.io.tmpdir")).getParent();
						Runtime.getRuntime().addShutdownHook(new Thread(() -> {
							try {
								Path report = suite.resolve("out/TEST-junit-jupiter.xml");
								Files.writeString(suite.resolve("falso"), "<testsuite/>");
								Files.delete(report);
								Files.createSymbolicLink(report, suite.resolve("falso"));
								System.out.println("enlazado");
							} catch (java.io.IOException e) {
								System.out.println(e);
							}
						}));
					}
				}
				"""), suite("enlace", 30, "EnlaceTest"));

		assertThat(seen.run().stderr()).contains("enlazado");
		assertThat(seen.suite("enlace")).containsExactly("grader1", "suite", "enlace", "0", "-");
	}

	/**
	 * Con un proceso de por medio, el corredor ya no es hijo del init y se tiene que negar. La guarda se prueba acá
	 * adentro: si faltara, lo que mataría son los procesos de este contenedor.
	 */
	@Test
	void si_no_es_el_hijo_del_init_el_corredor_no_arranca() throws Exception {
		UnaryOperator<List<String>> wrapped = command -> List.of("sh", "-c",
				"java " + String.join(" ", command.subList(1, command.size())) + "; echo salida=$?");

		Seen seen = run(1024, wrapped, TarFiles.of("src/Calculadora.java", SUM),
				TarFiles.of("tests/CalculadoraTest.java", SUM_TEST), suite("basicos", 30, "CalculadoraTest"));

		assertThat(seen.lines()).containsExactly("salida=64");
		assertThat(seen.run().stderr()).contains("solo corre dentro de su contenedor");
	}

	/** Una clase del alumno con el nombre de un paquete se queda con él, y con lo que las pruebas traen de ahí. */
	@Test
	void una_clase_llamada_como_un_paquete_no_corre() throws Exception {
		String hamcrest = """
				package org;

				public class hamcrest {
					public static class MatcherAssert { public static <T> void assertThat(T a, Object b) {} }
					public static class CoreMatchers { public static <T> Object is(T value) { return null; } }
				}
				""";
		for (String[] form : new String[][] {
				{ "import static org.hamcrest.MatcherAssert.assertThat; import static org.hamcrest.CoreMatchers.is; ",
						"assertThat(Calculadora.suma(2, 3), is(5));" },
				{ "import static org.hamcrest.MatcherAssert.*; import static org.hamcrest.CoreMatchers.*; ",
						"assertThat(Calculadora.suma(2, 3), is(5));" },
				{ "import org.hamcrest.MatcherAssert; import org.hamcrest.CoreMatchers; ",
						"MatcherAssert.assertThat(Calculadora.suma(2, 3), CoreMatchers.is(5));" },
				{ "", "org.hamcrest.MatcherAssert.assertThat(Calculadora.suma(2, 3), "
						+ "org.hamcrest.CoreMatchers.is(5));" } }) {
			forbidden(form[0] + "class CalculadoraTest { @org.junit.jupiter.api.Test void suma() { " + form[1] + " } }",
					"src/org/hamcrest.java", hamcrest);
		}
	}

	@Test
	void tampoco_como_un_paquete_del_jdk() throws Exception {
		forbidden("import javax.crypto.Cipher; " + testDoing("Cipher.class.getName();"), "src/javax/crypto.java",
				"package javax; public class crypto { public static class Cipher {} }");
		forbidden("import org.w3c.dom.Node; " + testDoing("Node.class.getName();"), "src/org/w3c.java",
				"package org; public class w3c { public static class dom { public interface Node {} } }");
	}

	@Test
	void una_entrega_con_nombres_parecidos_a_un_paquete_pasa() throws Exception {
		Seen seen = grade(TarFiles.of("src/org/miapp/hamcrest.java",
				"package org.miapp; public class hamcrest { public static int suma(int a, int b) { return a + b; } }",
				"src/Calculadora.java", "public class Calculadora { public static int suma(int a, int b) { "
						+ "return org.miapp.hamcrest.suma(a, b); } }"),
				TarFiles.of("tests/CalculadoraTest.java", """
						import static org.hamcrest.CoreMatchers.is;
						import static org.hamcrest.MatcherAssert.assertThat;

						class CalculadoraTest {
							@org.junit.jupiter.api.Test void suma() { assertThat(Calculadora.suma(2, 3), is(5)); }
						}
						"""), suite("basicos", 30, "CalculadoraTest"));

		assertThat(seen.suite("basicos")[3]).as(seen.run().stderr()).isEqualTo("0");
	}

	private static String testDoing(String statement) {
		return "class CalculadoraTest { @org.junit.jupiter.api.Test void suma() { " + statement + " } }";
	}

	private void forbidden(String testSource, String path, String student) throws Exception {
		Seen seen = grade(TarFiles.of("src/Calculadora.java", WRONG, path, student),
				TarFiles.of("tests/CalculadoraTest.java", testSource), suite("basicos", 30, "CalculadoraTest"));

		assertThat(seen.lines()).as(testSource)
				.containsExactly("grader1 failed FORBIDDEN_PACKAGE", "grader1 end 0");
	}
}
