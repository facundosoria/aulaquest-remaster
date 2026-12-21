package com.aulaquest.market.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Tomar una unidad y editar el total contra lo vendido (criterio 4 de la spec). */
class StockRulesTest {

	@Test
	void tomar_una_unidad_baja_lo_disponible_y_sin_limite_sigue_sin_limite() {
		assertThat(StockRules.takeOne(10)).isEqualTo(9);
		assertThat(StockRules.takeOne(1)).isZero();
		assertThat(StockRules.takeOne(null)).isNull();
	}

	@Test
	void agotada_no_se_toma_otra_unidad() {
		assertThat(StockRules.soldOut(0)).isTrue();
		assertThat(StockRules.soldOut(1)).isFalse();
		assertThat(StockRules.soldOut(null)).isFalse();
		assertThatThrownBy(() -> StockRules.takeOne(0)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void con_3_vendidas_el_total_en_2_no_y_en_5_quedan_2() {
		assertThatThrownBy(() -> StockRules.availableAfterEdit(2, 3)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
		assertThat(StockRules.availableAfterEdit(5, 3)).isEqualTo(2);
		assertThat(StockRules.availableAfterEdit(3, 3)).isZero();
	}
}
