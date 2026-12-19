package com.aulaquest.theoretical.domain.grading;

import com.aulaquest.theoretical.domain.rules.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MatchingCorrectorTest {

	private final Corrector corrector = new MatchingCorrector();
	private final String clave = "{\"pairs\":{\"l1\":\"r1\",\"l2\":\"r2\",\"l3\":\"r3\",\"l4\":\"r4\"}}";

	@Test
	void pares_acertados_sobre_el_total() {
		assertThat(nota("{\"pairs\":{\"l1\":\"r1\",\"l2\":\"r2\",\"l3\":\"r4\",\"l4\":\"r3\"}}")).isEqualByComparingTo("0.5");
		assertThat(nota("{\"pairs\":{\"l1\":\"r1\",\"l2\":\"r2\",\"l3\":\"r3\",\"l4\":\"r4\"}}")).isEqualByComparingTo("1");
		assertThat(nota("{\"pairs\":{\"l1\":\"r1\"}}")).isEqualByComparingTo("0.25");
		assertThat(nota("{\"pairs\":{}}")).isEqualByComparingTo("0");
	}

	@Test
	void mal_formada_da_0() {
		assertThat(nota("{\"pairs\":[\"l1\",\"r1\"]}")).isEqualByComparingTo("0");
		assertThat(nota("{\"pairs\":{\"l1\":1}}")).isEqualByComparingTo("0");
		assertThat(corrector.score(Json.parse(clave), null)).isEqualByComparingTo("0");
	}

	private java.math.BigDecimal nota(String respuesta) {
		return corrector.score(Json.parse(clave), Json.parse(respuesta));
	}
}
