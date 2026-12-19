package com.aulaquest.theoretical.domain.grading;

import com.aulaquest.theoretical.domain.rules.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrderingCorrectorTest {

	private final Corrector corrector = new OrderingCorrector();
	private final String clave = "{\"order\":[\"a\",\"b\",\"c\"]}";

	@Test
	void todo_o_nada_por_identificador() {
		assertThat(nota("{\"order\":[\"a\",\"b\",\"c\"]}")).isEqualByComparingTo("1");
		assertThat(nota("{\"order\":[\"a\",\"c\",\"b\"]}")).isEqualByComparingTo("0");
		assertThat(nota("{\"order\":[\"a\",\"b\"]}")).isEqualByComparingTo("0");
		assertThat(nota("{\"order\":[\"a\",\"b\",1]}")).isEqualByComparingTo("0");
		assertThat(corrector.score(Json.parse(clave), null)).isEqualByComparingTo("0");
	}

	private java.math.BigDecimal nota(String respuesta) {
		return corrector.score(Json.parse(clave), Json.parse(respuesta));
	}
}
