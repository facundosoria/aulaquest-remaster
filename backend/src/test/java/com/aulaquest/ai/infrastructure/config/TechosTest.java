package com.aulaquest.ai.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class TechosTest {

	/** Un techo de costo que no entraría en los contadores no deja arrancar. */
	@Test
	void el_techo_de_costo_llega_hasta_cien_mil_dolares() {
		assertThatNoException().isThrownBy(() -> techos("100000"));
		assertThatIllegalArgumentException().isThrownBy(() -> techos("100000.01"));
	}

	private static AiProperties.Ceilings techos(String cost) {
		return new AiProperties.Ceilings(1, 1, new BigDecimal(cost), 1, 1, 1);
	}
}
