package com.aulaquest.identity.domain;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TermsRuleTest {

	private static final Instant DEADLINE = Instant.parse("2030-01-16T12:00:00Z");

	@Test
	void sin_versiones_por_aceptar_no_falta_nada() {
		assertThat(TermsRule.pending(null, null, true, DEADLINE)).isEmpty();
	}

	@Test
	void frena_desde_la_fecha_y_no_antes() {
		assertThat(TermsRule.pending(3, DEADLINE, true, DEADLINE.minus(Duration.ofNanos(1000))))
				.contains(new TermsRule.Pending(3, DEADLINE, false));
		assertThat(TermsRule.pending(3, DEADLINE, true, DEADLINE))
				.contains(new TermsRule.Pending(3, DEADLINE, true));
	}

	@Test
	void con_la_exigencia_apagada_se_dice_lo_que_falta_y_no_frena() {
		assertThat(TermsRule.pending(1, DEADLINE, false, DEADLINE.plus(Duration.ofDays(400))))
				.contains(new TermsRule.Pending(1, DEADLINE, false));
	}
}
