package com.aulaquest.community.domain.rules;

import java.util.ArrayList;
import java.util.List;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La parte pura del criterio 4: las etiquetas se normalizan y su largo se revisa después de normalizar. */
class TagNamesTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"Programación | programacion",
			"  Base de   Datos  | base-de-datos",
			"snake_case_tag | snake-case-tag",
			"ÁRBOLES BINARIOS | arboles-binarios",
			"Ñandú | nandu",
			"a\tb c | a-b-c",
			"İstanbul | istanbul",
	})
	void la_etiqueta_se_normaliza(String raw, String esperada) {
		assertThat(TagNames.key(raw)).isEqualTo(esperada);
	}

	/** Una sílaba hangul decompuesta son tres letras: se recompone antes de contar. */
	@Test
	void cincuenta_silabas_hangul_pasan_y_cincuenta_y_una_no() {
		assertThat(TagNames.key("한".repeat(50))).isEqualTo("한".repeat(50));
		assertThatThrownBy(() -> TagNames.key("한".repeat(51))).isInstanceOf(ProblemException.class);
	}

	@Test
	void cincuenta_con_i_mayuscula_con_punto_pasan_y_cincuenta_y_una_no() {
		assertThat(TagNames.key("İ".repeat(50))).isEqualTo("i".repeat(50));
		assertValidation(() -> TagNames.key("İ".repeat(51)));
	}

	@Test
	void cincuenta_despues_de_normalizar_pasan_aunque_lo_crudo_tenga_mas() {
		// 50 letras con un acento combinante cada una: 100 puntos de código crudos, 50 normalizados.
		assertThat(TagNames.key("é".repeat(50))).isEqualTo("e".repeat(50));
		assertValidation(() -> TagNames.key("é".repeat(51)));
	}

	@Test
	void cincuenta_y_una_letras_no_pasan() {
		assertThat(TagNames.key("a".repeat(50))).hasSize(50);
		assertValidation(() -> TagNames.key("a".repeat(51)));
	}

	@Test
	void un_emoji_cuenta_uno() {
		assertThat(TagNames.key("😀".repeat(50))).isEqualTo("😀".repeat(50));
		assertValidation(() -> TagNames.key("😀".repeat(51)));
	}

	@Test
	void una_etiqueta_sin_letras_o_con_nul_es_400() {
		assertValidation(() -> TagNames.key(null));
		assertValidation(() -> TagNames.key(""));
		assertValidation(() -> TagNames.key("   "));
		assertValidation(() -> TagNames.key("́́"));
		assertValidation(() -> TagNames.key("a\0b"));
	}

	@Test
	void una_etiqueta_cruda_de_mas_de_200_es_400_sin_normalizarla() {
		assertValidation(() -> TagNames.key("a".repeat(201)));
		assertValidation(() -> TagNames.key("é".repeat(101)));
	}

	@Test
	void hasta_cinco_etiquetas_distintas_en_el_orden_en_que_vinieron() {
		assertThat(TagNames.keys(List.of("Uno", "dos", "Tres", "cuatro", "cinco")))
				.containsExactly("uno", "dos", "tres", "cuatro", "cinco");
		assertValidation(() -> TagNames.keys(List.of("a", "b", "c", "d", "e", "f")));
	}

	@Test
	void una_etiqueta_repetida_cuenta_una_vez() {
		assertThat(TagNames.keys(List.of("Java", "java", "JAVA", "Base de datos", "base-de-datos", "x", "y", "z")))
				.containsExactly("java", "base-de-datos", "x", "y", "z");
	}

	@Test
	void sin_etiquetas_es_una_lista_vacia() {
		assertThat(TagNames.keys(null)).isEmpty();
		assertThat(TagNames.keys(List.of())).isEmpty();
	}

	@Test
	void una_lista_cruda_de_mas_de_20_es_400_aunque_se_repitan() {
		List<String> veintiuna = new ArrayList<>();
		for (int i = 0; i < 21; i++) {
			veintiuna.add("java");
		}
		assertValidation(() -> TagNames.keys(veintiuna));
		assertThat(TagNames.keys(veintiuna.subList(0, 20))).containsExactly("java");
	}

	private static void assertValidation(Runnable action) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
