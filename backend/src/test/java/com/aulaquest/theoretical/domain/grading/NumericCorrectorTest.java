package com.aulaquest.theoretical.domain.grading;

import com.aulaquest.theoretical.domain.rules.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NumericCorrectorTest {

	private final Corrector corrector = new NumericCorrector();

	@Test
	void justo_en_la_tolerancia_si_y_un_millonesimo_afuera_no() {
		String clave = "{\"value\":3.14,\"tolerance\":0.01}";
		assertThat(nota(clave, "3.15")).isEqualByComparingTo("1");
		assertThat(nota(clave, "3.13")).isEqualByComparingTo("1");
		assertThat(nota(clave, "3.150001")).isEqualByComparingTo("0");
		assertThat(nota(clave, "3.129999")).isEqualByComparingTo("0");
		assertThat(nota("{\"value\":2,\"tolerance\":0}", "2.0")).isEqualByComparingTo("1");
	}

	@Test
	void un_texto_o_sin_respuesta_da_0() {
		assertThat(corrector.score(Json.parse("{\"value\":2,\"tolerance\":0}"), Json.parse("{\"value\":\"2\"}")))
				.isEqualByComparingTo("0");
		assertThat(corrector.score(Json.parse("{\"value\":2,\"tolerance\":0}"), null)).isEqualByComparingTo("0");
	}

	private java.math.BigDecimal nota(String clave, String valor) {
		return corrector.score(Json.parse(clave), Json.parse("{\"value\":" + valor + "}"));
	}
}
