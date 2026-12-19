package com.aulaquest.economy.domain.rules;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LivesCapTest {

	@Test
	void en_una_compra_entran_todas_o_ninguna() {
		assertThat(LivesCap.purchaseFits(1, 2, 3)).isTrue();
		assertThat(LivesCap.purchaseFits(2, 2, 3)).isFalse();
		assertThat(LivesCap.purchaseFits(3, 1, 3)).isFalse();
	}

	@Test
	void fuera_de_una_compra_se_corta_en_el_maximo() {
		assertThat(LivesCap.fitting(2, 2, 3)).isEqualTo(1);
		assertThat(LivesCap.fitting(1, 2, 3)).isEqualTo(2);
		assertThat(LivesCap.fitting(3, 2, 3)).isZero();
		assertThat(LivesCap.fitting(5, 1, 3)).isZero();
	}

	@Test
	void sumar_cero_o_menos_es_un_error_de_programacion() {
		assertThatThrownBy(() -> LivesCap.fitting(0, 0, 3)).isInstanceOf(IllegalArgumentException.class);
	}
}
