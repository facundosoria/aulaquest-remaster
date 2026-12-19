package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Veredicto, monedas y XP en el borde (criterios 12, 17, 18 y 20). */
class RewardsTest {

	private static final Map<String, Object> PAR_01 = Map.of("easy", 100, "medium", 250, "hard", 500);
	private static final Map<String, Object> PAR_03 = Map.of("mandatory", 100, "optional", 50);

	@Test
	void la_nota_igual_al_umbral_aprueba_y_una_centesima_menos_no() {
		assertThat(Verdict.passed(new BigDecimal("60.00"), 60)).isTrue();
		assertThat(Verdict.passed(new BigDecimal("59.99"), 60)).isFalse();
		assertThat(Verdict.passed(BigDecimal.ZERO, 0)).isTrue();
	}

	@Test
	void las_monedas_son_las_del_desafio_o_las_de_par03_segun_sea_obligatorio() {
		assertThat(Rewards.coins(null, false, PAR_03)).isEqualTo(50);
		assertThat(Rewards.coins(null, true, PAR_03)).isEqualTo(100);
		assertThat(Rewards.coins(7, true, PAR_03)).isEqualTo(7);
		assertThat(Rewards.coins(0, false, PAR_03)).isZero();
	}

	@Test
	void la_xp_maxima_es_la_del_desafio_o_la_de_par01_por_dificultad() {
		assertThat(Rewards.xpMax(null, Difficulty.BASIC, PAR_01)).isEqualTo(100);
		assertThat(Rewards.xpMax(null, Difficulty.MEDIUM, PAR_01)).isEqualTo(250);
		assertThat(Rewards.xpMax(null, Difficulty.ADVANCED, PAR_01)).isEqualTo(500);
		assertThat(Rewards.xpMax(30, Difficulty.ADVANCED, PAR_01)).isEqualTo(30);
	}

	@Test
	void xp_con_maxima_250_en_el_borde() {
		assertThat(Rewards.xp(250, new BigDecimal("80"))).isEqualTo(200);
		assertThat(Rewards.xp(250, new BigDecimal("100.00"))).isEqualTo(250);
		// 249,75 redondea a 250, pero con nota menor que 100 el tope es la máxima menos 1.
		assertThat(Rewards.xp(250, new BigDecimal("99.9"))).isEqualTo(249);
		assertThat(Rewards.xp(250, new BigDecimal("99.99"))).isEqualTo(249);
		assertThat(Rewards.xp(250, BigDecimal.ZERO)).isZero();
	}

	@Test
	void la_xp_redondea_hacia_arriba_desde_la_mitad() {
		// 3 × 50 / 100 = 1,5 → 2; 3 × 49,99 / 100 = 1,4997 → 1.
		assertThat(Rewards.xp(3, new BigDecimal("50"))).isEqualTo(2);
		assertThat(Rewards.xp(3, new BigDecimal("49.99"))).isEqualTo(1);
		assertThat(Rewards.xp(0, new BigDecimal("80"))).isZero();
		assertThat(Rewards.xp(1, new BigDecimal("99"))).isZero();
	}

	@Test
	void solo_la_primera_aprobacion_paga_y_desaprobado_no_paga() {
		assertThat(Rewards.award(true, false, 50, 250, new BigDecimal("80"))).isEqualTo(new Rewards.Award(50, 200));
		assertThat(Rewards.award(true, true, 50, 250, new BigDecimal("80"))).isEqualTo(Rewards.Award.NONE);
		assertThat(Rewards.award(false, false, 50, 250, new BigDecimal("40"))).isEqualTo(Rewards.Award.NONE);
	}
}
