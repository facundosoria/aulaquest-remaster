package com.aulaquest.ai.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

class QuotaTest {

	private static final Quota.Limits LIMITS = new Quota.Limits(2, 100, new BigDecimal("1.00"));

	private static final Quota.Counter EMPTY = new Quota.Counter(Quota.Amount.ZERO, Quota.Amount.ZERO);

	private static Quota.Amount amount(int calls, long tokens, String cost) {
		return new Quota.Amount(calls, tokens, new BigDecimal(cost));
	}

	@Test
	void justo_en_cada_tope_entra_y_uno_mas_no() {
		assertThat(Quota.reserve(EMPTY, amount(2, 100, "1.000000"), LIMITS)).isPresent();
		assertThat(Quota.reserve(EMPTY, amount(3, 100, "1"), LIMITS)).isEmpty();
		assertThat(Quota.reserve(EMPTY, amount(2, 101, "1"), LIMITS)).isEmpty();
		assertThat(Quota.reserve(EMPTY, amount(2, 100, "1.000001"), LIMITS)).isEmpty();
		assertThat(Quota.reserve(EMPTY, amount(1, 1, "0"), new Quota.Limits(0, 100, null))).isEmpty();
		assertThat(Quota.reserve(EMPTY, amount(1, 1, "999"), new Quota.Limits(1, 1, null))).isPresent();
	}

	@Test
	void lo_reservado_cuenta_contra_el_tope_igual_que_lo_gastado() {
		Quota.Counter counter = new Quota.Counter(amount(1, 40, "0.5"), amount(1, 60, "0.5"));

		assertThat(Quota.reserve(counter, amount(1, 0, "0"), LIMITS)).isEmpty();
		assertThat(Quota.reserve(counter, amount(0, 1, "0"), LIMITS)).isEmpty();
	}

	@Test
	void el_ajuste_cambia_la_reserva_por_lo_gastado_y_liberar_no_gasta() {
		Quota.Amount reservation = amount(1, 60, "0.5");
		Quota.Counter reserved = Quota.reserve(EMPTY, reservation, LIMITS).orElseThrow();

		Quota.Counter settled = Quota.settle(reserved, reservation, amount(1, 70, "0.7"));
		assertThat(settled.spent()).isEqualTo(amount(1, 70, "0.7"));
		assertThat(settled.reserved().calls()).isZero();
		assertThat(settled.reserved().tokens()).isZero();
		assertThat(settled.reserved().cost()).isEqualByComparingTo("0");

		Quota.Counter released = Quota.release(reserved, reservation);
		assertThat(released.spent()).isEqualTo(Quota.Amount.ZERO);
		assertThat(released.reserved().calls()).isZero();
		// Devolver dos veces la misma reserva es un error, no un cupo de más.
		assertThatIllegalStateException().isThrownBy(() -> Quota.release(released, reservation));
	}

	@Test
	void la_entrada_se_estima_en_un_token_cada_tres_caracteres_hacia_arriba() {
		var prompt = new PromptAssembler.Prompt("abcd",
				List.of(new PromptMessage(PromptMessage.Role.PERSON, "\uD835\uDC00\uD835\uDC00\uD835\uDC00")));

		assertThat(Quota.estimateInputTokens(prompt)).isEqualTo(3);
	}

	@Test
	void el_costo_lleva_seis_decimales_y_nunca_queda_por_debajo_de_la_tarifa() {
		assertThat(CostEstimate.of(1000, new BigDecimal("0.0006"))).isEqualTo(new BigDecimal("0.000600"));
		assertThat(CostEstimate.of(1, new BigDecimal("0.0006"))).isEqualTo(new BigDecimal("0.000001"));
		assertThat(CostEstimate.of(0, new BigDecimal("0.0006"))).isEqualByComparingTo("0");
	}
}
