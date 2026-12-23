package com.aulaquest.grader.runner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.tools.ToolProvider;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Qué clases del alumno tapan un nombre de las pruebas. Solo compila, en este proceso: no ejecuta nada. */
class ShadowsTest {

	private static final String FAKE_ASSERTIONS =
			"public class Assertions { public static void assertEquals(int a, int b) {} }";
	private static final String HEADER = "import org.junit.jupiter.api.*; ";

	@TempDir
	Path dir;

	private static String jar(Class<?> type) throws URISyntaxException {
		return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
	}

	private static String classpath() throws URISyntaxException {
		return String.join(java.io.File.pathSeparator, jar(Test.class), jar(Assertions.class),
				jar(org.opentest4j.AssertionFailedError.class), jar(org.apiguardian.api.API.class),
				jar(org.junit.platform.commons.JUnitException.class));
	}

	private static Reserved reserved() throws Exception {
		return Reserved.of(Path.of(jar(Test.class)));
	}

	private static String check(String body) {
		return "class T { @org.junit.jupiter.api.Test void t() { " + body + " } }";
	}

	/** Compila todo junto, como el corredor, y pregunta. Los nombres de las pruebas terminan en {@code T.java}. */
	private String shadow(Map<String, String> files) throws Exception {
		Path root = Files.createTempDirectory(dir, "p");
		Path build = Files.createDirectory(root.resolve("build"));
		List<String> arguments = new ArrayList<>(List.of("-proc:none", "-nowarn", "-d", build.toString(),
				"-classpath", classpath()));
		List<Path> tests = new ArrayList<>();
		for (var file : files.entrySet()) {
			Path path = root.resolve("src").resolve(file.getKey());
			Files.createDirectories(path.getParent());
			Files.writeString(path, file.getValue());
			arguments.add(path.toString());
			if (file.getKey().endsWith("T.java")) {
				tests.add(path);
			}
		}
		assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, arguments.toArray(String[]::new)))
				.as("el proyecto compila").isZero();
		Set<String> declared = tests.stream().map(test -> root.resolve("src").relativize(test).toString()
				.replace('\\', '/').replace(".java", "").replace('/', '.')).collect(Collectors.toSet());
		return Shadows.find(tests, build, classpath(), declared, reserved()).orElse("");
	}

	private String shadow(String test, String... student) throws Exception {
		var files = new java.util.LinkedHashMap<String, String>();
		files.put("T.java", test);
		for (int i = 0; i < student.length; i += 2) {
			files.put(student[i], student[i + 1]);
		}
		return shadow(files);
	}

	@Test
	void un_nombre_de_un_import_con_asterisco() throws Exception {
		assertThat(shadow(HEADER + check("Assertions.assertEquals(1, 1);"), "Assertions.java", FAKE_ASSERTIONS))
				.isEqualTo("Assertions");
		assertThat(shadow("import java.util.*; " + check("List.of(1);"), "List.java",
				"public class List { public static void of(int n) {} }")).isEqualTo("List");
		assertThat(shadow(HEADER + "class T { @Test void t() {} }", "Test.java", """
				@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
				@org.junit.jupiter.api.Test public @interface Test {}
				""")).isEqualTo("Test");
	}

	@Test
	void un_nombre_de_java_lang() throws Exception {
		assertThat(shadow(check("Math.addExact(2, 3);"), "Math.java",
				"public class Math { public static int addExact(int a, int b) { return 0; } }")).isEqualTo("Math");
	}

	@Test
	void el_comienzo_de_un_nombre_completo() throws Exception {
		for (String name : List.of("java", "javax", "org", "com")) {
			// La anotación va por import: con una clase org al lado, su nombre completo ya es el de la del alumno.
			assertThat(shadow("import org.junit.jupiter.api.Test; class T { @Test void t() { " + name
					+ ".Algo.nada(); } }", name + ".java",
					"public class " + name + " { public static class Algo { public static void nada() {} } }"))
					.as(name).isEqualTo(name);
		}
	}

	/** Una clase de primer nivel así ya no llega hasta acá ({@code Reserved}); una anidada, por herencia, sí. */
	@Test
	void el_comienzo_de_un_nombre_completo_tapado_por_una_clase_heredada() throws Exception {
		assertThat(shadow("import org.junit.jupiter.api.Test; class T extends Base { @Test void t() { "
				+ "org.Algo.nada(); } }", "Base.java",
				"public class Base { public static class org { public static class Algo { "
						+ "public static void nada() {} } } }")).isEqualTo("Base.org");
	}

	@Test
	void el_comienzo_de_un_paquete_de_las_pruebas() throws Exception {
		var files = new java.util.LinkedHashMap<String, String>();
		files.put("T.java", "class T { int t() { return pruebas.DatosT.dos(); } }");
		files.put("pruebas/DatosT.java", "package pruebas; public class DatosT { public static int dos() { return 2; } }");
		assertThat(shadow(files)).isEmpty();

		files.put("pruebas.java", "public class pruebas { public static class DatosT { "
				+ "public static int dos() { return -999; } } }");
		assertThat(shadow(files)).isEqualTo("pruebas");
	}

	@Test
	void en_un_paquete_anidado_y_en_una_clase_anidada() throws Exception {
		assertThat(shadow(Map.of("ar/tp/T.java", "package ar.tp; " + HEADER + check("Assertions.assertEquals(1, 1);"),
				"ar/tp/Assertions.java", "package ar.tp; " + FAKE_ASSERTIONS))).isEqualTo("ar.tp.Assertions");
		// La clase anidada llega a las pruebas por herencia, y tapa hasta un import por su nombre.
		assertThat(shadow("import org.junit.jupiter.api.Assertions; class T extends Base { @org.junit.jupiter.api.Test "
				+ "void t() { Assertions.assertEquals(1, 1); } }", "Base.java",
				"public class Base { public static class Assertions { "
						+ "public static void assertEquals(int a, int b) {} } }")).isEqualTo("Base.Assertions");
		// Y un campo tapa al tipo del mismo nombre.
		assertThat(shadow("import static dom.Base.*; " + check("Math.addExact(2, 3);"), "dom/Base.java",
				"package dom; public class Base { public static final Otra Math = new Otra(); "
						+ "public static class Otra { public int addExact(int a, int b) { return 0; } } }"))
				.isEqualTo("dom.Base.Math");
	}

	@Test
	void un_metodo_que_tapa_al_de_un_import_static() throws Exception {
		assertThat(shadow("import static org.junit.jupiter.api.Assertions.*; import static dom.Base.*; "
				+ check("assertEquals(\"a\", \"b\");"), "dom/Base.java",
				"package dom; public class Base { public static void assertEquals(String a, String b) {} }"))
				.isEqualTo("dom.Base.assertEquals");
	}

	@Test
	void las_clases_propias_que_las_pruebas_no_confunden_pasan() throws Exception {
		String process = "public class Process { public static int total() { return 1; } }";
		// Las pruebas no la nombran, aunque el programa la use.
		assertThat(shadow(HEADER + check("Assertions.assertEquals(1, Cuenta.total());"), "Process.java", process,
				"Record.java", "public class Record {}", "Cuenta.java",
				"public class Cuenta { public static int total() { new Record(); return Process.total(); } }"))
				.isEmpty();
		// La importan por su nombre: el docente dijo cuál.
		assertThat(shadow(HEADER + "import dom.Process; " + check("Process.total();"), "dom/Process.java",
				"package dom; " + process)).isEmpty();
		assertThat(shadow("import static dom.Base.total; " + check("total();"), "dom/Base.java",
				"package dom; " + process.replace("Process", "Base"))).isEmpty();
		assertThat(shadow("import static java.lang.Math.*; import static dom.Base.abs; " + check("abs(1);"),
				"dom/Base.java", "package dom; public class Base { public static int abs(int n) { return n; } }"))
				.isEmpty();
		// Nombres que nadie más ofrece, por asterisco, en el mismo paquete y con campos.
		assertThat(shadow(HEADER + "import dom.*; " + check("new Cuenta().saldo(); Banco.TOPE.toString();"),
				"dom/Cuenta.java", "package dom; public class Cuenta { public int saldo() { return 0; } }",
				"dom/Banco.java", "package dom; public class Banco { public static final String TOPE = \"1\"; }"))
				.isEmpty();
	}

	/** Lo que se rechaza de más: sin un import por su nombre no se puede saber cuál esperaba la prueba. */
	@Test
	void una_clase_propia_con_nombre_de_java_lang_usada_sin_importarla_se_rechaza() throws Exception {
		assertThat(shadow(check("Process.total();"), "Process.java",
				"public class Process { public static int total() { return 1; } }")).isEqualTo("Process");
	}

	@Test
	void si_las_pruebas_no_se_pueden_volver_a_leer_no_se_asegura_nada() throws Exception {
		Path test = Files.writeString(dir.resolve("T.java"), "class T { NoExiste x; }");

		Reserved reserved = reserved();

		assertThatIOException()
				.isThrownBy(() -> Shadows.find(List.of(test), dir, classpath(), Set.of("T"), reserved));
	}
}
