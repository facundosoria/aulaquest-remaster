package com.aulaquest.grading.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import com.aulaquest.grading.domain.rules.WarningBudget.Line;
import org.junit.jupiter.api.Test;

class WarningBudgetTest {

	private static final Instant AHORA = Instant.parse("2026-12-23T12:00:00Z");

	private final WarningBudget tope = new WarningBudget();

	@Test
	void deja_20_avisos_una_sola_linea_de_mas_y_nada_hasta_la_ventana_siguiente() {
		for (int i = 0; i < WarningBudget.MAX_PER_WINDOW; i++) {
			assertThat(tope.take(AHORA)).isEqualTo(Line.WARN);
		}
		assertThat(tope.take(AHORA)).isEqualTo(Line.MORE);
		assertThat(tope.take(AHORA.plusSeconds(2))).isEqualTo(Line.NOTHING);
		assertThat(tope.take(AHORA.plus(WarningThrottle.EVERY).minusMillis(1))).isEqualTo(Line.NOTHING);

		assertThat(tope.take(AHORA.plus(WarningThrottle.EVERY))).isEqualTo(Line.WARN);
	}

	@Test
	void dos_pedidos_a_la_vez_no_entran_juntos() throws InterruptedException {
		Candado.haceEsperar(tope, () -> tope.take(AHORA));
	}
}
