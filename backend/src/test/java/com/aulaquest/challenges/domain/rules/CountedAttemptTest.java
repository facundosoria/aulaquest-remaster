package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeResultStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Qué intento cuenta y el estado del resultado (criterio 21). */
class CountedAttemptTest {

	private static final CountedAttempt.Graded UNO = intento(1, "40", false);
	private static final CountedAttempt.Graded DOS = intento(2, "90", true);
	private static final CountedAttempt.Graded TRES = intento(3, "70", true);

	@Test
	void best_es_la_nota_mas_alta_y_empatada_la_primera() {
		assertThat(CountedAttempt.BEST.select(List.of(TRES, UNO, DOS))).contains(DOS);
		CountedAttempt.Graded otroNoventa = intento(4, "90.00", true);
		assertThat(CountedAttempt.BEST.select(List.of(otroNoventa, DOS))).contains(DOS);
	}

	@Test
	void last_es_el_ultimo_corregido_por_numero() {
		assertThat(CountedAttempt.LAST.select(List.of(TRES, UNO, DOS))).contains(TRES);
		assertThat(CountedAttempt.LAST.select(List.of(UNO, intento(2, "70", true)))).hasValueSatisfying(
				g -> assertThat(g.score()).isEqualByComparingTo("70"));
	}

	@Test
	void first_passed_es_el_primero_aprobado_o_ninguno() {
		assertThat(CountedAttempt.FIRST_PASSED.select(List.of(TRES, UNO, DOS))).contains(DOS);
		assertThat(CountedAttempt.FIRST_PASSED.select(List.of(UNO))).isEmpty();
	}

	@Test
	void sin_corregidos_no_cuenta_ninguno() {
		for (CountedAttempt regla : CountedAttempt.values()) {
			assertThat(regla.select(List.of())).isEmpty();
		}
	}

	@Test
	void el_resultado_pasa_de_en_curso_a_desaprobado_y_a_aprobado() {
		assertThat(ResultStatus.of(false, 0, 0)).isEqualTo(ChallengeResultStatus.IN_PROGRESS);
		assertThat(ResultStatus.of(false, 1, 0)).isEqualTo(ChallengeResultStatus.FAILED);
		assertThat(ResultStatus.of(true, 2, 0)).isEqualTo(ChallengeResultStatus.PASSED);
		assertThat(ResultStatus.of(false, 1, 1)).isEqualTo(ChallengeResultStatus.IN_PROGRESS);
		assertThat(ResultStatus.of(false, 2, 1)).isEqualTo(ChallengeResultStatus.FAILED);
	}

	private static CountedAttempt.Graded intento(int numero, String nota, boolean aprobo) {
		return new CountedAttempt.Graded(UUID.randomUUID(), numero, new BigDecimal(nota), aprobo);
	}
}
