package com.aulaquest.theoretical.domain.grading;

import com.aulaquest.theoretical.domain.rules.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ShortAnswerCorrectorTest {

	private final Corrector corrector = new ShortAnswerCorrector();

	@Test
	void sin_tildes_mayusculas_ni_espacios_en_los_extremos() {
		String clave = "{\"accepted\":[\"zanahoria\"],\"typoTolerance\":false}";
		assertThat(nota(clave, "Zanahória ")).isEqualByComparingTo("1");
		assertThat(nota(clave, "  ZANAHORIA")).isEqualByComparingTo("1");
		assertThat(nota(clave, "zanahorias")).isEqualByComparingTo("0");
		assertThat(nota(clave, "   ")).isEqualByComparingTo("0");
	}

	@Test
	void con_tolerancia_una_letra_en_una_palabra_de_5_si_y_de_4_no() {
		assertThat(nota("{\"accepted\":[\"perro\"],\"typoTolerance\":true}", "pero")).isEqualByComparingTo("1");
		assertThat(nota("{\"accepted\":[\"perro\"],\"typoTolerance\":false}", "pero")).isEqualByComparingTo("0");
		assertThat(nota("{\"accepted\":[\"gato\"],\"typoTolerance\":true}", "gata")).isEqualByComparingTo("0");
		// De 5 a 8 letras, una; desde 9, dos.
		assertThat(nota("{\"accepted\":[\"elefante\"],\"typoTolerance\":true}", "elefnate")).isEqualByComparingTo("0");
		assertThat(nota("{\"accepted\":[\"hipopotamo\"],\"typoTolerance\":true}", "hipopotomo")).isEqualByComparingTo("1");
		assertThat(nota("{\"accepted\":[\"hipopotamo\"],\"typoTolerance\":true}", "hypopotomo")).isEqualByComparingTo("1");
		assertThat(nota("{\"accepted\":[\"hipopotamo\"],\"typoTolerance\":true}", "hypopotomu")).isEqualByComparingTo("0");
	}

	@Test
	void cualquiera_de_las_aceptadas_y_mal_formada_da_0() {
		String clave = "{\"accepted\":[\"rojo\",\"colorado\"],\"typoTolerance\":false}";
		assertThat(nota(clave, "Colorado")).isEqualByComparingTo("1");
		assertThat(corrector.score(Json.parse(clave), Json.parse("{\"text\":7}"))).isEqualByComparingTo("0");
		assertThat(corrector.score(Json.parse(clave), null)).isEqualByComparingTo("0");
	}

	private java.math.BigDecimal nota(String clave, String texto) {
		return corrector.score(Json.parse(clave), Json.parse("{\"text\":" + Json.write(tools.jackson.databind.node.JsonNodeFactory.instance.stringNode(texto)) + "}"));
	}
}
