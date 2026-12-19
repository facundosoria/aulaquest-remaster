package com.aulaquest.theoretical.domain.grading;

import com.aulaquest.theoretical.domain.rules.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MultipleChoiceCorrectorTest {

	private final Corrector corrector = new MultipleChoiceCorrector();

	@Test
	void single_vale_1_solo_con_la_correcta_y_sola() {
		String clave = "{\"mode\":\"SINGLE\",\"correct\":\"b\"}";
		assertThat(nota(clave, "{\"selected\":[\"b\"]}")).isEqualByComparingTo("1");
		assertThat(nota(clave, "{\"selected\":[\"a\"]}")).isEqualByComparingTo("0");
		assertThat(nota(clave, "{\"selected\":[\"a\",\"b\"]}")).isEqualByComparingTo("0");
	}

	@Test
	void con_penalidad_mal_resta_y_en_blanco_no() {
		String clave = "{\"mode\":\"SINGLE\",\"correct\":\"b\",\"floor\":-100}";
		assertThat(nota(clave, "{\"selected\":[\"a\"]}")).isEqualByComparingTo("-1");
		assertThat(nota(clave, "{\"selected\":[]}")).isEqualByComparingTo("0");
		assertThat(corrector.score(Json.parse(clave), null)).isEqualByComparingTo("0");
	}

	@Test
	void weighted_suma_los_pesos_sobre_los_positivos_entre_el_piso_y_1() {
		String clave = "{\"mode\":\"WEIGHTED\",\"weights\":{\"a\":33.33,\"b\":33.33,\"c\":33.33,\"d\":-50}}";
		assertThat(nota(clave, "{\"selected\":[\"a\",\"b\",\"c\"]}")).isEqualByComparingTo("1");
		assertThat(nota(clave, "{\"selected\":[\"a\"]}")).isEqualByComparingTo("0.3333");
		assertThat(nota(clave, "{\"selected\":[\"a\",\"d\"]}")).isEqualByComparingTo("0");
		assertThat(nota(clave, "{\"selected\":[\"d\"]}")).isEqualByComparingTo("0");
		String conPiso = "{\"mode\":\"WEIGHTED\",\"weights\":{\"a\":100,\"d\":-100},\"floor\":-100}";
		assertThat(nota(conPiso, "{\"selected\":[\"d\"]}")).isEqualByComparingTo("-1");
	}

	@Test
	void una_respuesta_mal_formada_da_0_y_no_lanza() {
		String clave = "{\"mode\":\"SINGLE\",\"correct\":\"b\",\"floor\":-100}";
		assertThat(nota(clave, "{\"selected\":\"b\"}")).isEqualByComparingTo("0");
		assertThat(nota(clave, "[1,2]")).isEqualByComparingTo("0");
		assertThat(nota("{\"mode\":\"OTRO\"}", "{\"selected\":[\"b\"]}")).isEqualByComparingTo("0");
	}

	private java.math.BigDecimal nota(String clave, String respuesta) {
		return corrector.score(Json.parse(clave), Json.parse(respuesta));
	}
}
