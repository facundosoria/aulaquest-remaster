package com.aulaquest.challenges.domain.rules;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Intentos gratis y vida en juego (criterios 10 y 18). */
class AttemptBudgetTest {

	@Test
	void con_un_reintento_el_1_y_el_2_son_gratis_y_el_3_pone_una_vida() {
		assertThat(AttemptBudget.lifeAtStake(1, 1, false)).isFalse();
		assertThat(AttemptBudget.lifeAtStake(2, 1, false)).isFalse();
		assertThat(AttemptBudget.lifeAtStake(3, 1, false)).isTrue();
		assertThat(AttemptBudget.lifeAtStake(4, 1, false)).isTrue();
	}

	@Test
	void sin_reintentos_el_primero_es_gratis_y_el_segundo_pone_una_vida() {
		assertThat(AttemptBudget.lifeAtStake(1, 0, false)).isFalse();
		assertThat(AttemptBudget.lifeAtStake(2, 0, false)).isTrue();
	}

	@Test
	void quien_ya_aprobo_no_pone_una_vida() {
		assertThat(AttemptBudget.lifeAtStake(3, 1, true)).isFalse();
		assertThat(AttemptBudget.lifeAtStake(10, 0, true)).isFalse();
	}

	@Test
	void los_gratis_que_quedan() {
		assertThat(AttemptBudget.freeAttemptsLeft(0, 1)).isEqualTo(2);
		assertThat(AttemptBudget.freeAttemptsLeft(1, 1)).isEqualTo(1);
		assertThat(AttemptBudget.freeAttemptsLeft(2, 1)).isZero();
		assertThat(AttemptBudget.freeAttemptsLeft(5, 1)).isZero();
	}

	@Test
	void un_numero_o_reintentos_imposibles_son_un_error_de_programacion() {
		assertThatThrownBy(() -> AttemptBudget.lifeAtStake(0, 0, false)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AttemptBudget.lifeAtStake(1, -1, false)).isInstanceOf(IllegalArgumentException.class);
	}
}
