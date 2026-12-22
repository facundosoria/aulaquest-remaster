package com.aulaquest.practical.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.practical.domain.rules.SaveLimits.CheckedSave;
import com.aulaquest.practical.domain.rules.SaveLimits.FileInput;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los topes de un guardado, en bytes UTF-8 (criterio 14). */
class SaveLimitsTest {

	private static final int MIB = 1024 * 1024;

	@Test
	void un_guardado_lleva_los_archivos_y_los_borrados_revisados() {
		CheckedSave guardado = SaveLimits.check(List.of(new FileInput("src/App.java", "class App {}"),
				new FileInput("vacio.txt", "")), List.of("viejo.txt"));

		assertThat(guardado.files()).extracting(f -> f.path().value()).containsExactly("src/App.java", "vacio.txt");
		assertThat(guardado.files()).extracting(SaveLimits.CheckedFile::bytes).containsExactly(12, 0);
		assertThat(guardado.deleted()).extracting(WorkspacePath::value).containsExactly("viejo.txt");
	}

	@Test
	void con_100_rutas_entre_archivos_y_borrados_entra_y_con_101_no() {
		List<FileInput> sesenta = archivos(60, "x");
		List<String> cuarenta = IntStream.range(0, 40).mapToObj(i -> "borrado-" + i).toList();
		List<String> cuarentaYUno = IntStream.range(0, 41).mapToObj(i -> "borrado-" + i).toList();

		assertThat(SaveLimits.check(sesenta, cuarenta).files()).hasSize(60);
		assertThat(SaveLimits.check(archivos(100, "x"), null).files()).hasSize(100);
		assertRechazado(sesenta, cuarentaYUno);
		assertRechazado(archivos(101, "x"), null);
	}

	@Test
	void sin_ninguna_ruta_no_hay_guardado() {
		assertRechazado(List.of(), List.of());
		assertRechazado(null, null);
	}

	@Test
	void una_ruta_no_se_repite_ni_entre_archivos_ni_con_los_borrados() {
		assertRechazado(List.of(new FileInput("a.txt", "1"), new FileInput("a.txt", "2")), null);
		assertRechazado(List.of(new FileInput("a.txt", "1")), List.of("a.txt"));
		assertRechazado(null, List.of("a.txt", "a.txt"));
	}

	@Test
	void dos_rutas_que_solo_cambian_en_mayusculas_son_distintas() {
		assertThat(SaveLimits.check(List.of(new FileInput("a.txt", "1"), new FileInput("A.txt", "2")), null).files())
				.hasSize(2);
	}

	@Test
	void una_ruta_no_es_carpeta_de_otra_ni_entre_archivos_ni_con_los_borrados() {
		assertRechazado(List.of(new FileInput("a", "1"), new FileInput("a/b", "2")), null);
		assertRechazado(List.of(new FileInput("x/y/z/w", "1"), new FileInput("x/y", "2")), null);
		assertRechazado(List.of(new FileInput("a/b", "1")), List.of("a"));
		assertRechazado(List.of(new FileInput("a", "1")), List.of("a/b"));
		assertRechazado(null, List.of("a", "a/b"));
		assertThat(SaveLimits.check(List.of(new FileInput("a", "1"), new FileInput("ab/c", "2"),
				new FileInput("a-b/c", "3"), new FileInput("d/a", "4")), List.of("d/b")).files()).hasSize(4);
	}

	@Test
	void cada_ruta_pasa_por_el_parser_de_rutas() {
		assertRechazado(List.of(new FileInput(".github/workflows/x.yml", "on: push")), null);
		assertRechazado(null, List.of("a/../b"));
		assertRechazado(List.of(new FileInput(null, "x")), null);
	}

	/** Una sílaba hangul son tres bytes y un emoji cuatro: se cuentan los bytes, no los caracteres. */
	@Test
	void un_archivo_de_1_MiB_justo_en_caracteres_de_mas_de_un_byte_entra_y_con_un_byte_mas_no() {
		String justo = "한".repeat((MIB - 4) / 3) + "😀" + "a".repeat((MIB - 4) % 3);
		assertThat(justo.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(MIB);

		assertThat(SaveLimits.check(List.of(new FileInput("a.txt", justo)), null).files().getFirst().bytes())
				.isEqualTo(MIB);
		assertRechazado(List.of(new FileInput("a.txt", justo + "a")), null);
	}

	@Test
	void un_archivo_de_1_MiB_de_ascii_entra_y_con_un_byte_mas_no() {
		assertThat(SaveLimits.check(List.of(new FileInput("a.txt", "a".repeat(MIB))), null).files()).hasSize(1);
		assertRechazado(List.of(new FileInput("a.txt", "a".repeat(MIB + 1))), null);
	}

	@Test
	void entre_todos_4_MiB_justos_entran_y_con_un_byte_mas_no() {
		String mib = "한".repeat((MIB - 1) / 3) + "a";
		List<FileInput> justos = new ArrayList<>(archivos(4, mib));

		assertThat(SaveLimits.check(justos, null).files()).hasSize(4);

		justos.add(new FileInput("uno-mas.txt", "a"));
		assertRechazado(justos, null);
	}

	@Test
	void el_contenido_mal_formado_o_ausente_no_entra() {
		assertRechazado(List.of(new FileInput("a.txt", "mitad suelta \ud83d")), null);
		assertRechazado(List.of(new FileInput("a.txt", "\ude00 al revés")), null);
		assertRechazado(List.of(new FileInput("a.txt", null)), null);
		List<FileInput> conNulo = new ArrayList<>();
		conNulo.add(null);
		assertRechazado(conNulo, null);
	}

	private static List<FileInput> archivos(int cuantos, String contenido) {
		return IntStream.range(0, cuantos).mapToObj(i -> new FileInput("archivo-" + i + ".txt", contenido)).toList();
	}

	private static void assertRechazado(List<FileInput> archivos, List<String> borrados) {
		assertThatThrownBy(() -> SaveLimits.check(archivos, borrados))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
