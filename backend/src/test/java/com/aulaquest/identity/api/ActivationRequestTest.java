package com.aulaquest.identity.api;

import com.aulaquest.identity.api.dto.ActivationRequest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Spring escribe los cuerpos con {@code toString} si se sube el nivel del log. */
class ActivationRequestTest {

	@Test
	void el_toString_no_trae_ni_el_token_ni_la_clave() {
		assertThat(new ActivationRequest("token-del-enlace", "clave elegida por la persona").toString())
				.doesNotContain("token-del-enlace", "clave elegida");
	}
}
