package com.aulaquest.theoretical.domain.grading;

import com.aulaquest.theoretical.domain.rules.Json;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TrueFalseCorrectorTest {

	private final Corrector corrector = new TrueFalseCorrector();

	@Test
	void bien_1_mal_el_piso_y_un_true_de_texto_no_cuenta() {
		assertThat(corrector.score(Json.parse("{\"value\":true}"), Json.parse("{\"value\":true}"))).isEqualByComparingTo("1");
		assertThat(corrector.score(Json.parse("{\"value\":true}"), Json.parse("{\"value\":false}"))).isEqualByComparingTo("0");
		assertThat(corrector.score(Json.parse("{\"value\":true,\"floor\":-100}"), Json.parse("{\"value\":false}")))
				.isEqualByComparingTo("-1");
		assertThat(corrector.score(Json.parse("{\"value\":true,\"floor\":-100}"), Json.parse("{\"value\":\"true\"}")))
				.isEqualByComparingTo("0");
	}

	/** La penalidad castiga el error, no la pregunta sin responder. */
	@Test
	void sin_responder_da_0_aunque_haya_penalidad() {
		assertThat(corrector.score(Json.parse("{\"value\":true,\"floor\":-100}"), null)).isEqualByComparingTo("0");
		assertThat(corrector.score(Json.parse("{\"value\":true,\"floor\":-100}"), Json.parse("{}"))).isEqualByComparingTo("0");
	}
}
