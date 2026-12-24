package com.aulaquest.grader.archive;

import static com.aulaquest.grader.archive.Tar.tar;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectAssemblerTest {

	@TempDir
	Path work;

	private static final Tar TESTS = tar().file("src/Suma.java", "inicial").file("tests/src/SumaTest.java", "prueba");

	private ProjectAssembler.Project assemble(Tar source, Tar tests) throws Exception {
		return ProjectAssembler.assemble(source.stream(), tests.stream(), work.resolve("p"));
	}

	private Map<String, String> onDisk() throws IOException {
		Path root = work.resolve("p");
		Map<String, String> found = new LinkedHashMap<>();
		try (Stream<Path> paths = Files.walk(root)) {
			for (Path path : paths.filter(Files::isRegularFile).toList()) {
				found.put(root.relativize(path).toString().replace('\\', '/'), Files.readString(path, UTF_8));
			}
		}
		return found;
	}

	@Test
	void junta_el_codigo_del_alumno_con_lo_que_esta_en_tests_y_no_con_el_resto_de_esa_rama() throws Exception {
		ProjectAssembler.Project project = assemble(tar().file("src/Suma.java", "resuelto"), TESTS);

		assertThat(onDisk()).containsExactlyInAnyOrderEntriesOf(
				Map.of("src/Suma.java", "resuelto", "src/SumaTest.java", "prueba"));
		assertThat(project.testFiles()).containsExactly("src/SumaTest.java");
		assertThat(project.ignored()).isZero();
	}

	@Test
	void las_pruebas_no_se_pisan_de_ninguna_forma() throws Exception {
		Tar tests = tar().file("tests/src/SumaTest.java", "prueba").file("tests/datos/Casos.java", "casos");

		ProjectAssembler.Project project = assemble(tar()
				.file("src/SumaTest.java", "trampa")
				.file("datos", "un archivo donde va una carpeta")
				.file("Tests/src/SumaTest.java", "trampa")
				.file("lib/junit.jar", "trampa")
				.file("out/SumaTest.class", "trampa")
				.file("src/Suma.java", "resuelto"), tests);

		assertThat(onDisk()).containsExactlyInAnyOrderEntriesOf(Map.of("src/SumaTest.java", "prueba",
				"datos/Casos.java", "casos", "src/Suma.java", "resuelto"));
		assertThat(project.ignored()).isEqualTo(5);
	}

	@Test
	void el_alumno_no_abre_una_carpeta_que_solo_difiere_en_mayusculas_de_la_de_una_prueba() throws Exception {
		ProjectAssembler.Project project = assemble(tar().file("SRC/Otro.java", "en Windows es la misma"), TESTS);

		assertThat(onDisk()).containsOnlyKeys("src/SumaTest.java");
		assertThat(project.ignored()).isEqualTo(1);
	}

	@Test
	void el_alumno_no_hace_una_carpeta_donde_va_una_prueba_ni_un_archivo_donde_va_una_carpeta() throws Exception {
		Tar tests = tar().file("tests/src/SumaTest.java", "prueba").file("tests/casos.java/Uno.java", "uno");

		ProjectAssembler.Project project = assemble(tar()
				.file("src/SumaTest.java/x.java", "trampa")
				.file("casos.java", "trampa"), tests);

		assertThat(onDisk()).containsOnlyKeys("src/SumaTest.java", "casos.java/Uno.java");
		assertThat(project.ignored()).isEqualTo(2);
	}

	@Test
	void de_las_pruebas_solo_entran_los_java_y_nunca_la_solucion_del_docente() throws Exception {
		Tar tests = tar().file("tests/src/SumaTest.java", "prueba")
				.file("tests/reference/src/Suma.java", "solucion")
				.file("tests/grading.yml", "puntos")
				.file("tests/GRADING.YML.d/answer-key.yml", "respuestas")
				.file("tests/datos/casos.txt", "casos")
				.file("tests/src/reference/Ayuda.java", "un paquete que se llama asi");

		ProjectAssembler.Project project = assemble(tar(), tests);

		assertThat(onDisk()).containsOnlyKeys("src/SumaTest.java", "src/reference/Ayuda.java");
		assertThat(project.testFiles()).containsExactly("src/SumaTest.java", "src/reference/Ayuda.java");
	}

	@Test
	void una_rama_de_pruebas_con_solo_la_solucion_y_la_configuracion_esta_vacia() {
		for (String folder : new String[] { "reference", "Reference", "REFERENCE" }) {
			Tar tests = tar().file("tests/" + folder + "/Suma.java", "solucion").file("tests/grading.yml", "puntos");

			assertThatThrownBy(() -> assemble(tar(), tests)).hasMessage("TESTS_EMPTY");
		}
		assertThat(work).isEmptyDirectory();
	}

	@Test
	void del_alumno_solo_entra_lo_de_un_proyecto_java() throws Exception {
		Tar source = tar();
		for (String kept : new String[] { "src/A.java", "src/a.properties", "a.sql", "a.yml", "a.yaml", "a.json",
				"pom.xml", "a.txt", "a.csv", "a.html", "src/rebuild/B.java", "build.txt", "src/main/java/app/build/Builder.java",
				"api/src/main/java/game/target/Target.java" }) {
			source.file(kept, "");
		}
		for (String left : new String[] { "target/generated/C.java", "sub/Target/C.java", ".git/config.txt",
				".idea/a.xml", ".mvn/wrapper/MavenWrapperDownloader.java", "web/node_modules/a.json", "build/D.java",
				"lib/junit.jar", "out/A.class", "mvnw", "build/src/E.java", "src/node_modules/a.json", "src/.idea/a.xml", "META-INF/services/org.junit.jupiter.api.extension.Extension" }) {
			source.file(left, "");
		}

		ProjectAssembler.Project project = assemble(source, TESTS);

		assertThat(onDisk()).containsOnlyKeys("src/A.java", "src/a.properties", "a.sql", "a.yml", "a.yaml", "a.json",
				"pom.xml", "a.txt", "a.csv", "a.html", "src/rebuild/B.java", "build.txt", "src/main/java/app/build/Builder.java",
				"api/src/main/java/game/target/Target.java", "src/SumaTest.java");
		assertThat(project.ignored()).isEqualTo(14);
	}

	@Test
	void si_un_archivo_es_hostil_no_queda_nada_y_dice_cual_de_los_dos() {
		Tar bad = tar().file("bueno.java", "x").entry('2', Tar.ROOT + "clave", new byte[0]);

		assertThatThrownBy(() -> assemble(bad, TESTS)).hasMessage("SOURCE_ENTRY_TYPE");
		assertThatThrownBy(() -> assemble(tar().file("a", "x"), bad)).hasMessage("TESTS_ENTRY_TYPE");
		assertThat(work).isEmptyDirectory();
	}

	@Test
	void sin_nada_en_tests_se_rechaza() {
		assertThatThrownBy(() -> assemble(tar().file("a", "x"), tar().file("src/SumaTest.java", "prueba")))
				.hasMessage("TESTS_EMPTY");
		assertThat(work).isEmptyDirectory();
	}

	@Test
	void si_el_disco_falla_a_mitad_se_borra_lo_escrito() {
		Map<String, byte[]> files = new LinkedHashMap<>();
		files.put("a", new byte[1]);
		files.put("a/b", new byte[1]);

		assertThatThrownBy(() -> ProjectAssembler.write(work.resolve("p"), files)).isInstanceOf(IOException.class);
		assertThat(work).isEmptyDirectory();
	}

	@Test
	void una_carpeta_que_ya_existe_no_se_toca() throws Exception {
		Files.writeString(Files.createDirectory(work.resolve("p")).resolve("ya"), "estaba");

		assertThatThrownBy(() -> assemble(tar().file("a", "x"), TESTS)).isInstanceOf(IOException.class);
		assertThat(onDisk()).containsOnlyKeys("ya");
	}

	@Test
	void no_hereda_los_permisos_del_archivo() throws Exception {
		assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));

		assemble(tar().file("correr.txt", "x"), TESTS);

		assertThat(Files.getPosixFilePermissions(work.resolve("p/correr.txt")))
				.isEqualTo(PosixFilePermissions.fromString("rw-r--r--"));
	}

	// ---- La solución del docente (grading-confianza/T4)

	private ProjectAssembler.Project assembleSolution(Tar source, Tar tests) throws Exception {
		return ProjectAssembler.assemble(source.stream(), tests.stream(), work.resolve("p"),
				ProjectAssembler.Code.REFERENCE);
	}

	private static Tar withSolution() {
		return tar().file("tests/src/SumaTest.java", "prueba").file("tests/reference/src/Suma.java", "resuelto")
				.file("tests/reference/src/Nueva.java", "nueva");
	}

	@Test
	void la_solucion_va_encima_de_main_sin_su_prefijo_y_reemplaza_lo_que_se_llama_igual() throws Exception {
		ProjectAssembler.Project project = assembleSolution(
				tar().file("src/Suma.java", "inicial").file("src/Otro.java", "de main"), withSolution());

		assertThat(onDisk()).containsExactlyInAnyOrderEntriesOf(Map.of("src/Suma.java", "resuelto", "src/Nueva.java",
				"nueva", "src/Otro.java", "de main", "src/SumaTest.java", "prueba"));
		assertThat(project.testFiles()).containsExactly("src/SumaTest.java");
	}

	@Test
	void en_una_entrega_ningun_archivo_de_la_solucion_llega_al_disco() throws Exception {
		assemble(tar().file("src/Suma.java", "del alumno"), withSolution());

		assertThat(onDisk()).containsExactlyInAnyOrderEntriesOf(
				Map.of("src/Suma.java", "del alumno", "src/SumaTest.java", "prueba"));
	}

	@Test
	void la_solucion_gana_tambien_si_solo_cambian_las_mayusculas_y_las_pruebas_le_ganan_a_ella() throws Exception {
		assembleSolution(tar().file("lib/Suma.java", "inicial"), tar().file("tests/src/SumaTest.java", "prueba")
				.file("tests/reference/Lib/SUMA.java", "resuelto").file("tests/reference/src/SumaTest.java", "otra"));

		assertThat(onDisk()).containsExactlyInAnyOrderEntriesOf(
				Map.of("Lib/SUMA.java", "resuelto", "src/SumaTest.java", "prueba"));
	}

	@Test
	void la_carpeta_de_la_solucion_se_reconoce_con_cualquier_mayuscula() throws Exception {
		assembleSolution(tar().file("src/Suma.java", "inicial"), tar().file("tests/src/SumaTest.java", "prueba")
				.file("tests/REFERENCE/src/Suma.java", "resuelto"));

		assertThat(onDisk()).containsExactlyInAnyOrderEntriesOf(
				Map.of("src/Suma.java", "resuelto", "src/SumaTest.java", "prueba"));
	}

	@Test
	void un_archivo_de_la_solucion_donde_main_tiene_una_carpeta_se_rechaza() {
		Tar main = tar().file("src/app/Suma.java", "inicial");
		for (String loose : new String[] { "tests/reference/src", "tests/reference/SRC/App" }) {
			Tar tests = tar().file("tests/src/SumaTest.java", "prueba").file(loose, "suelto");

			assertThatThrownBy(() -> assembleSolution(main, tests)).isInstanceOfSatisfying(ArchiveRejected.class,
					e -> assertThat(e.reason()).isEqualTo("REFERENCE_HIDES_FOLDER"));
			assertThat(work.resolve("p")).doesNotExist();
		}
	}

	@Test
	void una_carpeta_de_la_solucion_con_otras_mayusculas_no_hace_desaparecer_a_las_vecinas() {
		Tar main = tar().file("src/com/app/A.java", "inicial").file("src/com/app/B.java", "vecina");
		Tar tests = tar().file("tests/src/SumaTest.java", "prueba").file("tests/reference/Src/com/app/A.java", "resuelto");

		assertThatThrownBy(() -> assembleSolution(main, tests)).isInstanceOfSatisfying(ArchiveRejected.class,
				e -> assertThat(e.reason()).isEqualTo("REFERENCE_HIDES_FOLDER"));
		assertThat(work.resolve("p")).doesNotExist();
	}

	@Test
	void las_mayusculas_de_main_tampoco_importan() throws Exception {
		Tar loose = tar().file("tests/src/SumaTest.java", "prueba").file("tests/reference/src", "suelto");
		assertThatThrownBy(() -> assembleSolution(tar().file("Src/App/Suma.java", "inicial"), loose))
				.isInstanceOfSatisfying(ArchiveRejected.class,
						e -> assertThat(e.reason()).isEqualTo("REFERENCE_HIDES_FOLDER"));

		// Reemplazada entera, no se pierde nada: entra con el nombre de la solución.
		assembleSolution(tar().file("Src/App/Suma.java", "inicial"), tar().file("tests/src/SumaTest.java", "prueba")
				.file("tests/reference/src/app/Suma.java", "resuelto"));
		assertThat(onDisk()).containsExactlyInAnyOrderEntriesOf(
				Map.of("src/app/Suma.java", "resuelto", "src/SumaTest.java", "prueba"));
	}

	@Test
	void lo_de_main_que_no_viaja_no_cuenta_como_perdido() throws Exception {
		assembleSolution(tar().file("docs/x.pdf", "de main").file("src/Suma.java", "inicial"),
				tar().file("tests/src/SumaTest.java", "prueba").file("tests/reference/docs", "suelto")
						.file("tests/reference/src/Suma.java", "resuelto"));

		assertThat(onDisk()).containsExactlyInAnyOrderEntriesOf(
				Map.of("src/Suma.java", "resuelto", "src/SumaTest.java", "prueba"));
	}

	@Test
	void sin_un_java_de_la_solucion_que_llegue_al_proyecto_se_rechaza() {
		Tar main = tar().file("src/Suma.java", "inicial");
		for (Tar tests : new Tar[] { tar().file("tests/src/SumaTest.java", "prueba"),
				tar().file("tests/src/SumaTest.java", "prueba").file("tests/reference/datos.txt", "1"),
				tar().file("tests/src/SumaTest.java", "prueba").file("tests/reference/target/Suma.java", "no entra"),
				tar().file("tests/src/SumaTest.java", "prueba").file("tests/reference/src/SumaTest.java", "tapada") }) {
			assertThatThrownBy(() -> assembleSolution(main, tests)).isInstanceOfSatisfying(ArchiveRejected.class,
					e -> assertThat(e.reason()).isEqualTo("REFERENCE_EMPTY"));
			assertThat(work.resolve("p")).doesNotExist();
		}
	}

	@Test
	void los_topes_se_cuentan_con_main_y_la_solucion_juntos() throws Exception {
		Tar main = tar();
		Tar more = tar().file("tests/src/SumaTest.java", "prueba");
		Tar same = tar().file("tests/src/SumaTest.java", "prueba");
		String big = "a".repeat(TarReader.MAX_FILE_BYTES);
		for (int i = 0; i < 3; i++) {
			main.file("src/A" + i + ".java", big);
			more.file("tests/reference/src/B" + i + ".java", big);
			same.file("tests/reference/src/A" + i + ".java", big);
		}
		assertThatThrownBy(() -> assembleSolution(main, more)).isInstanceOfSatisfying(ArchiveRejected.class,
				e -> assertThat(e.reason()).isEqualTo("SOURCE_TOTAL_TOO_LARGE"));
		// Lo reemplazado no cuenta dos veces: los mismos 60 MiB en los mismos nombres son 30.
		assertThat(assembleSolution(main, same).testFiles()).hasSize(1);
	}

	@Test
	void los_archivos_de_main_y_de_la_solucion_suman_para_el_tope_de_entradas() {
		Tar main = tar();
		Tar tests = tar().file("tests/src/SumaTest.java", "prueba");
		for (int i = 0; i < TarReader.MAX_ENTRIES / 2 + 1; i++) {
			main.file("src/A" + i + ".java", "");
			tests.file("tests/reference/src/B" + i + ".java", "");
		}
		assertThatThrownBy(() -> assembleSolution(main, tests)).isInstanceOfSatisfying(ArchiveRejected.class,
				e -> assertThat(e.reason()).isEqualTo("SOURCE_TOO_MANY_ENTRIES"));
	}
}
