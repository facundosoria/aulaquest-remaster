package com.aulaquest.challenges.domain.rules;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Cuándo vence un intento: el antes de los dos, o ninguno. */
class AttemptExpiryTest {

	private static final Instant ABRE = Instant.parse("2026-12-19T12:00:00Z");

	@Test
	void con_tiempo_y_sin_vencimiento_vence_a_los_minutos() {
		assertThat(AttemptExpiry.expiresAt(ABRE, 30, null)).isEqualTo(ABRE.plusSeconds(1800));
	}

	@Test
	void sin_tiempo_vence_con_el_desafio() {
		Instant vence = ABRE.plusSeconds(60);
		assertThat(AttemptExpiry.expiresAt(ABRE, null, vence)).isEqualTo(vence);
	}

	@Test
	void con_los_dos_vence_el_que_llega_antes() {
		assertThat(AttemptExpiry.expiresAt(ABRE, 30, ABRE.plusSeconds(600))).isEqualTo(ABRE.plusSeconds(600));
		assertThat(AttemptExpiry.expiresAt(ABRE, 5, ABRE.plusSeconds(600))).isEqualTo(ABRE.plusSeconds(300));
	}

	@Test
	void sin_ninguno_no_vence() {
		assertThat(AttemptExpiry.expiresAt(ABRE, null, null)).isNull();
		assertThat(AttemptExpiry.expired(null, ABRE.plusSeconds(1_000_000))).isFalse();
	}

	@Test
	void esta_vencido_desde_su_hora_incluida() {
		Instant cierra = ABRE.plusSeconds(60);
		assertThat(AttemptExpiry.expired(cierra, cierra.minusMillis(1))).isFalse();
		assertThat(AttemptExpiry.expired(cierra, cierra)).isTrue();
		assertThat(AttemptExpiry.expired(cierra, cierra.plusSeconds(1))).isTrue();
	}
}
