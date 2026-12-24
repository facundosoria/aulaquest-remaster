package com.aulaquest.grading.domain.rules;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.aulaquest.grading.domain.rules.ResultLimits.CheckedResult;
import com.aulaquest.grading.domain.rules.ResultLimits.SuiteInput;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La parte pura de los criterios 13 y 15: los topes del resultado, en el borde. */
class ResultLimitsTest {

	private static final List<SuiteInput> UNA = List.of(suite("basicos", "7.5", "10", 3, 4));
	private static final String IMAGEN = "sha256:" + "0123456789abcdef".repeat(4);

	@Test
	void un_resultado_valido_pasa_con_sus_suites() {
		CheckedResult resultado = completed(UNA, "salida", "errores");

		assertThat(resultado.suites()).singleElement().satisfies(suite -> {
			assertThat(suite.earned()).isEqualByComparingTo("7.5");
			assertThat(suite.passedTests()).isEqualTo(3);
		});
		assertThat(resultado.stdout()).isEqualTo("salida");
		assertThat(resultado.hash()).hasSize(64);
	}

	@Test
	void llega_a_50_suites_y_no_a_51() {
		assertThat(completed(suites(50), null, null).suites()).hasSize(50);
		invalido(() -> completed(suites(51), null, null));
	}

	@Test
	void la_salida_llega_a_64_kib_en_utf8_y_no_a_un_byte_mas() {
		String justo = "a".repeat(ResultLimits.MAX_OUTPUT_BYTES);
		assertThat(completed(UNA, justo, justo).stdout()).hasSize(ResultLimits.MAX_OUTPUT_BYTES);
		invalido(() -> completed(UNA, justo + "a", null));
		invalido(() -> completed(UNA, null, justo + "a"));
	}

	/** Contar caracteres en vez de bytes dejaría pasar tres veces más: esto lo atrapa. */
	@Test
	void la_salida_se_mide_en_bytes_y_no_en_caracteres() {
		// 21.845 sílabas hangul son 65.535 bytes; una más pasa el tope con muchos menos caracteres que 65.536.
		String hangul = "한".repeat(ResultLimits.MAX_OUTPUT_BYTES / 3);
		assertThat(hangul.getBytes(StandardCharsets.UTF_8)).hasSize(65_535);
		assertThat(completed(UNA, hangul + "a", null)).isNotNull();

		invalido(() -> completed(UNA, hangul + "한", null));
		invalido(() -> completed(UNA, "😀".repeat(ResultLimits.MAX_OUTPUT_BYTES / 4 + 1), null));
	}

	@Test
	void la_salida_se_guarda_sin_nul_y_con_los_sustitutos_sueltos_cambiados() {
		CheckedResult resultado = completed(UNA, "a\u0000b", "x\uD800y\uDC00z😀");

		assertThat(resultado.stdout()).isEqualTo("ab");
		assertThat(resultado.stderr()).isEqualTo("x�y�z😀");
	}

	/** Un NUL no ocupa lugar en lo que se guarda: 64 KiB de letras más NUL pasan. */
	@Test
	void la_salida_se_mide_ya_normalizada() {
		assertThat(completed(UNA, "a".repeat(ResultLimits.MAX_OUTPUT_BYTES) + "\u0000\u0000", null)).isNotNull();
		// Una mitad suelta se guarda como U+FFFD, de tres bytes.
		invalido(() -> completed(UNA, "a".repeat(ResultLimits.MAX_OUTPUT_BYTES - 2) + "\uD800", null));
	}

	@Test
	void los_puntos_van_de_0_a_un_millon_con_dos_decimales() {
		assertThat(completed(List.of(suite("s", "1000000", "1000000", 0, 0)), null, null)).isNotNull();
		assertThat(completed(List.of(suite("s", "0", "0.01", 0, 1)), null, null)).isNotNull();
		assertThat(completed(List.of(suite("s", "1.50", "2.500", 0, 1)), null, null)).isNotNull();
		invalido(() -> completed(List.of(suite("s", "-0.01", "1", 0, 1)), null, null));
		invalido(() -> completed(List.of(suite("s", "1", "1000000.01", 0, 1)), null, null));
		invalido(() -> completed(List.of(suite("s", "0.001", "1", 0, 1)), null, null));
		invalido(() -> completed(List.of(suite("s", "2", "1", 0, 1)), null, null));
		invalido(() -> completed(List.of(new SuiteInput("s", null, BigDecimal.ONE, 0, 1)), null, null));
	}

	@Test
	void las_aprobadas_no_pasan_las_totales_ni_las_totales_100000() {
		assertThat(completed(List.of(suite("s", "1", "1", 100_000, 100_000)), null, null)).isNotNull();
		invalido(() -> completed(List.of(suite("s", "1", "1", 5, 4)), null, null));
		invalido(() -> completed(List.of(suite("s", "1", "1", 0, 100_001)), null, null));
		invalido(() -> completed(List.of(suite("s", "1", "1", -1, 1)), null, null));
		invalido(() -> completed(List.of(new SuiteInput("s", BigDecimal.ONE, BigDecimal.ONE, null, 1)), null, null));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", ".oculta", "-x", "termina.", "con espacio", "con/barra", "ñandú", "a\u0000"})
	void el_id_de_la_suite_lleva_los_caracteres_del_viejo(String id) {
		invalido(() -> completed(List.of(suite(id, "1", "1", 1, 1)), null, null));
	}

	@Test
	void el_id_de_la_suite_llega_a_100_y_no_se_repite() {
		assertThat(completed(List.of(suite("a".repeat(100), "1", "1", 1, 1)), null, null)).isNotNull();
		assertThat(completed(List.of(suite("Ej_4.basicos-1", "1", "1", 1, 1)), null, null)).isNotNull();
		invalido(() -> completed(List.of(suite("a".repeat(101), "1", "1", 1, 1)), null, null));
		invalido(() -> completed(List.of(suite("s", "1", "1", 1, 1), suite("s", "1", "1", 1, 1)), null, null));
	}

	@Test
	void el_motivo_va_solo_con_rejected_y_ahi_es_obligatorio() {
		assertThat(ResultLimits.check("REJECTED", true, "SOURCE_TOO_LARGE", List.of(), null, null, 0L).reason())
				.isEqualTo("SOURCE_TOO_LARGE");
		assertThat(ResultLimits.check("REJECTED", true, "A".repeat(100), List.of(), null, null, 0L)).isNotNull();
		invalido(() -> ResultLimits.check("REJECTED", true, "A".repeat(101), List.of(), null, null, 0L));
		invalido(() -> ResultLimits.check("REJECTED", true, null, List.of(), null, null, 0L));
		invalido(() -> ResultLimits.check("REJECTED", true, "source too large", List.of(), null, null, 0L));
		invalido(() -> ResultLimits.check("REJECTED", true, "X", UNA, null, null, 0L));
		invalido(() -> ResultLimits.check("COMPLETED", false, "X", UNA, null, null, 0L));
	}

	@Test
	void un_timeout_o_memory_limit_guarda_sus_puntos_parciales() {
		CheckedResult timeout = ResultLimits.check("TIMEOUT", false, null, UNA, null, null, 130_000L);

		assertThat(timeout.suites()).singleElement().satisfies(s -> assertThat(s.earned()).isEqualByComparingTo("7.5"));
	}

	@Test
	void la_duracion_va_de_0_a_un_dia() {
		assertThat(ResultLimits.check("COMPLETED", false, null, UNA, null, null, ResultLimits.MAX_DURATION_MS)).isNotNull();
		invalido(() -> ResultLimits.check("COMPLETED", false, null, UNA, null, null, -1L));
		invalido(() -> ResultLimits.check("COMPLETED", false, null, UNA, null, null, ResultLimits.MAX_DURATION_MS + 1));
		invalido(() -> ResultLimits.check("COMPLETED", false, null, UNA, null, null, null));
	}

	@Test
	void el_mismo_resultado_da_el_mismo_hash_y_otro_no() {
		String base = completed(UNA, "o", "e").hash();

		assertThat(completed(List.of(suite("basicos", "7.50", "10.00", 3, 4)), "o", "e").hash()).isEqualTo(base);
		assertThat(completed(UNA, "o", "e2").hash()).isNotEqualTo(base);
		assertThat(completed(List.of(suite("basicos", "7.5", "10", 4, 4)), "o", "e").hash()).isNotEqualTo(base);
		assertThat(ResultLimits.check("TIMEOUT", false, null, UNA, "o", "e", 1L).hash()).isNotEqualTo(base);
	}

	/** Criterio 2 de grading-confianza: la forma de la imagen. */
	@Test
	void la_imagen_es_sha256_y_64_hexadecimales_en_minuscula() {
		assertThat(conImagen(IMAGEN).image()).isEqualTo(IMAGEN);
		assertThat(conImagen(null).image()).isNull();
		for (String mala : List.of("", IMAGEN.substring(0, IMAGEN.length() - 1), IMAGEN + "a",
				IMAGEN.replace("sha256:", "sha512:"), "sha256:" + "A".repeat(64), "sha256:" + "g".repeat(64),
				"sha256:" + "a".repeat(63) + " ", "imagen@" + IMAGEN)) {
			invalido(() -> conImagen(mala));
		}
	}

	/** Criterio 2 de grading-confianza: se mira la forma del motivo de una suite, no una lista. */
	@Test
	void el_motivo_de_una_suite_llega_a_100_y_uno_desconocido_pasa() {
		assertThat(completed(conMotivo("A".repeat(100)), null, null).suites().getFirst().reason()).hasSize(100);
		assertThat(completed(conMotivo("ALGO_QUE_NADIE_CONOCE"), null, null).suites().getFirst().reason())
				.isEqualTo("ALGO_QUE_NADIE_CONOCE");
		for (String malo : List.of("", "A".repeat(101), "no_whole", "NOT WHOLE", "E404", "AÑO")) {
			invalido(() -> completed(conMotivo(malo), null, null));
		}
	}

	/** Criterio 3: el número es el que daba el código antes de sumar la imagen y los motivos. */
	@Test
	void el_hash_de_un_resultado_sin_los_campos_nuevos_es_el_de_antes() {
		assertThat(completed(UNA, "salida", "errores").hash())
				.isEqualTo("13a0894d8f500bfae884efc165300d632bfe5f270d512c69aaf3b39c8d7829fe");
	}

	@Test
	void la_imagen_y_el_motivo_cambian_el_hash() {
		String base = completed(UNA, null, null).hash();
		String conImagen = conImagen(IMAGEN).hash();
		String conMotivo = completed(conMotivo("NOT_WHOLE"), null, null).hash();

		assertThat(conImagen).isNotEqualTo(base);
		assertThat(conImagen("sha256:" + "b".repeat(64)).hash()).isNotEqualTo(conImagen);
		assertThat(conMotivo).isNotEqualTo(base);
		assertThat(completed(conMotivo("NO_TESTS"), null, null).hash()).isNotEqualTo(conMotivo);
	}

	private static CheckedResult conImagen(String imagen) {
		return ResultLimits.check("COMPLETED", false, null, UNA, null, null, 1L, imagen);
	}

	private static List<SuiteInput> conMotivo(String motivo) {
		return List.of(new SuiteInput("basicos", new BigDecimal("7.5"), BigDecimal.TEN, 3, 4, motivo));
	}

	private static CheckedResult completed(List<SuiteInput> suites, String stdout, String stderr) {
		return ResultLimits.check("COMPLETED", false, null, suites, stdout, stderr, 1L);
	}

	private static SuiteInput suite(String id, String earned, String max, int passed, int total) {
		return new SuiteInput(id, new BigDecimal(earned), new BigDecimal(max), passed, total);
	}

	private static List<SuiteInput> suites(int cuantas) {
		List<SuiteInput> lista = new ArrayList<>();
		for (int i = 0; i < cuantas; i++) {
			lista.add(suite("s" + i, "1", "1", 1, 1));
		}
		return lista;
	}

	private static void invalido(org.assertj.core.api.ThrowableAssert.ThrowingCallable resultado) {
		assertThatThrownBy(resultado).isInstanceOf(ProblemException.class)
				.extracting(e -> ((ProblemException) e).type()).isEqualTo(ProblemType.VALIDATION_ERROR);
	}
}
