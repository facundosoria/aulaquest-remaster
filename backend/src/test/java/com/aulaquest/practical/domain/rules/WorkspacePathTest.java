package com.aulaquest.practical.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La ruta de un archivo del alumno: lista de lo permitido, segmento por segmento (criterio 14). */
class WorkspacePathTest {

	@ParameterizedTest
	@ValueSource(strings = {
			"Main.java",
			"src/main/java/Calculadora.java",
			"a",
			"con-guion_y.punto/archivo.TXT",
			".gitignore",
			".gitattributes",
			"docs/.github/nota.md",
			"github/workflows/x.yml",
			".githubx/a",
			"a/.gitkeep",
			"a..b",
			"auxiliar.c",
			"console.log",
			"com10",
			"src/null/x",
	})
	void una_ruta_relativa_con_los_caracteres_de_la_lista_entra(String ruta) {
		assertThat(WorkspacePath.parse(ruta).value()).isEqualTo(ruta);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"/a",
			"a/",
			"a//b",
			"a/./b",
			"a/../b",
			"..",
			".",
			"../a",
			"a/..",
			"a\\b",
			"C:/a",
			"a b",
			"a\tb",
			"a\nb",
			"a\u0000b",
			"a\u007fb",
			"a\u200bb",
			"a\u202eb",
			"ñ.txt",
			"한.txt",
			"a%2e%2e/b",
			"a~1",
			"a*",
			"a?b",
			"a:b",
			"a|b",
			"a;b",
			"a$b",
			"a\uff0fb",
			"a\u2215b",
			"\ud83d",
			"",
	})
	void lo_que_no_esta_en_la_lista_no_entra(String ruta) {
		assertRechazada(ruta);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			".github/workflows/x.yml",
			".github",
			".GitHub/workflows/x.yml",
			".GITHUB/a",
			".git/config",
			".git",
			".Git/hooks/pre-commit",
			".GIT/a",
			"src/.git/config",
			"a/b/.gIt",
	})
	void las_carpetas_de_git_y_de_github_no_se_tocan_con_cualquier_mayuscula(String ruta) {
		assertRechazada(ruta);
	}

	/** Git rechaza {@code .git.} y Windows no guarda un nombre que termina en punto ni uno de dispositivo. */
	@ParameterizedTest
	@ValueSource(strings = {
			".git./config",
			".git.../x",
			"a/.GIT./x",
			".github./workflows/x.yml",
			"a.",
			"a./b",
			"...",
			"src/notas..",
			"con",
			"PRN",
			"aux.c",
			"src/Nul.tar.gz",
			"com0",
			"com1.txt",
			"lpt9/x",
	})
	void lo_que_git_o_windows_no_aceptan_no_entra(String ruta) {
		assertRechazada(ruta);
	}

	@Test
	void falta_la_ruta() {
		assertThatThrownBy(() -> WorkspacePath.parse(null)).isInstanceOf(ProblemException.class);
	}

	@Test
	void con_255_bytes_entra_y_con_256_no() {
		String de255 = "a/".repeat(31) + "b".repeat(255 - 62);
		assertThat(de255).hasSize(255);

		assertThat(WorkspacePath.parse(de255).value()).isEqualTo(de255);
		assertRechazada(de255 + "b");
	}

	/**
	 * Todo lo permitido es ASCII: una ruta con caracteres de más de un byte no entra por sus caracteres, mida lo que
	 * mida. 85 sílabas hangul son 255 bytes y 85 caracteres.
	 */
	@Test
	void una_ruta_de_255_bytes_en_caracteres_de_mas_de_un_byte_no_entra_por_sus_caracteres() {
		assertRechazada("한".repeat(85));
	}

	@Test
	void con_32_niveles_entra_y_con_33_no() {
		String de32 = "a/".repeat(31) + "a";
		assertThat(WorkspacePath.parse(de32).segments()).hasSize(32);

		assertRechazada("a/" + de32);
	}

	@Test
	void los_segmentos_son_las_partes_entre_barras() {
		assertThat(WorkspacePath.parse("src/main/App.java").segments()).containsExactly("src", "main", "App.java");
	}

	@Test
	void el_constructor_es_el_parser_no_hay_ruta_sin_revisar() {
		assertThatThrownBy(() -> new WorkspacePath("../a")).isInstanceOf(ProblemException.class);
	}

	private static void assertRechazada(String ruta) {
		assertThatThrownBy(() -> WorkspacePath.parse(ruta))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
