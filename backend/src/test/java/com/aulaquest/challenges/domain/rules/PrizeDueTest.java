package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** La columna "Corresponde" de la tabla de {@code docs/specs/challenges-notas/spec.md}, con un premio de 100. */
class PrizeDueTest {

	@Test
	void aprobado_le_corresponde_el_premio_y_desaprobado_o_anulado_nada() {
		assertThat(PrizeDue.coins(true, 100, BigDecimal.ZERO, false)).isEqualTo(100);
		assertThat(PrizeDue.coins(false, 100, BigDecimal.ZERO, false)).isZero();
	}

	@Test
	void a_otro_intento_le_corresponde_lo_que_no_se_recupero_de_menos() {
		assertThat(PrizeDue.coins(true, 100, new BigDecimal("70.00"), false)).isEqualTo(30);
		assertThat(PrizeDue.coins(true, 100, new BigDecimal("130.00"), false)).isZero();
	}

	@Test
	void sin_centavos_hacia_abajo() {
		assertThat(PrizeDue.coins(true, 100, new BigDecimal("69.50"), false)).isEqualTo(30);
	}

	@Test
	void con_el_desafio_aprobado_en_otro_intento_no_le_corresponde_nada() {
		assertThat(PrizeDue.coins(true, 100, BigDecimal.ZERO, true)).isZero();
	}
}
