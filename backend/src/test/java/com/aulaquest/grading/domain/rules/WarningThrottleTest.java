package com.aulaquest.grading.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class WarningThrottleTest {

	private static final Instant AHORA = Instant.parse("2026-12-23T12:00:00Z");

	private final WarningThrottle freno = new WarningThrottle();

	@Test
	void avisa_una_vez_cada_diez_minutos_por_worker() {
		assertThat(freno.due("uno", AHORA)).isTrue();
		assertThat(freno.due("uno", AHORA.plusSeconds(2))).isFalse();
		assertThat(freno.due("dos", AHORA.plusSeconds(2))).isTrue();
		assertThat(freno.due("uno", AHORA.plus(WarningThrottle.EVERY).minusMillis(1))).isFalse();
		assertThat(freno.due("uno", AHORA.plus(WarningThrottle.EVERY))).isTrue();
	}

	@Test
	void dos_pedidos_a_la_vez_no_entran_juntos() throws InterruptedException {
		Candado.haceEsperar(freno, () -> freno.due("uno", AHORA));
	}

	@Test
	void recuerda_hasta_100_workers_y_olvida_al_que_hace_mas_que_no_pregunta() {
		for (int i = 0; i < WarningThrottle.MAX_WORKERS; i++) {
			assertThat(freno.due("w" + i, AHORA)).isTrue();
		}
		// El primero volvió a preguntar, así que el que se olvida con uno más es el segundo.
		assertThat(freno.due("w0", AHORA)).isFalse();
		assertThat(freno.due("de-mas", AHORA)).isTrue();

		assertThat(freno.due("w0", AHORA)).isFalse();
		assertThat(freno.due("w1", AHORA)).isTrue();
	}
}
