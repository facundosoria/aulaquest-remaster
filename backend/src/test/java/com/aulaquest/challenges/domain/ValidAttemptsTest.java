package com.aulaquest.challenges.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.spi.ClosedBy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Qué intento cuenta: el corregido y sin anular ({@code challenges-notas/spec.md}, criterios 14 y 17). */
class ValidAttemptsTest {

	private static final Instant AHORA = Instant.parse("2026-12-24T12:00:00Z");

	@Test
	void cuenta_el_corregido_hasta_que_se_anula() {
		Attempt intento = abierto();
		assertThat(intento.counts()).isFalse();

		intento.grade(new BigDecimal("80"), true, 50, 200, false, ClosedBy.STUDENT, AHORA);
		assertThat(intento.counts()).isTrue();

		intento.annul(UUID.randomUUID(), AHORA);

		assertThat(intento.counts()).isFalse();
		assertThat(intento.xpAwarded()).isZero();
		assertThat(intento.revision()).isEqualTo(1);
		assertThat(intento.passed()).isTrue();
		assertThat(intento.score()).isEqualByComparingTo("80");
		assertThat(intento.gradedByTeacher()).isFalse();
	}

	@Test
	void anular_es_definitivo_y_solo_de_un_corregido() {
		assertThatThrownBy(() -> abierto().annul(UUID.randomUUID(), AHORA)).isInstanceOf(IllegalStateException.class);
		Attempt intento = abierto();
		intento.grade(new BigDecimal("80"), true, 0, 0, false, ClosedBy.STUDENT, AHORA);
		intento.annul(UUID.randomUUID(), AHORA);

		assertThatThrownBy(() -> intento.annul(UUID.randomUUID(), AHORA)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> intento.correct(new BigDecimal("10"), false, 0, false))
				.isInstanceOf(IllegalStateException.class);
	}

	/** Lo que no se le pudo sacar queda anotado aunque estuviera aprobado. */
	@Test
	void en_un_anulado_lo_que_sigue_pagado_es_lo_no_recuperado() {
		Attempt intento = abierto();
		intento.grade(new BigDecimal("80"), true, 100, 0, false, ClosedBy.STUDENT, AHORA);
		intento.annul(UUID.randomUUID(), AHORA);

		intento.adjusted(new BigDecimal("70.00"), 0);

		assertThat(intento.unrecoveredCoins()).isEqualByComparingTo("70");
		assertThat(intento.coinsAwarded()).isEqualTo(70);
	}

	private static Attempt abierto() {
		return new Attempt(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, false, AHORA,
				null, 100, 250, false);
	}
}
