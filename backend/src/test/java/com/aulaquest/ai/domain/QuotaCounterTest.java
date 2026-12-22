package com.aulaquest.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.aulaquest.ai.domain.rules.Quota;
import org.junit.jupiter.api.Test;

/** La aritmética es de {@code QuotaTest}; acá, que el contador guarde lo que ella devuelve. */
class QuotaCounterTest {

	private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
	private static final LocalDate DAY = LocalDate.of(2026, 12, 21);

	private static Quota.Amount amount(int calls, long tokens, String cost) {
		return new Quota.Amount(calls, tokens, new BigDecimal(cost));
	}

	@Test
	void el_de_la_organizacion_no_tiene_cuenta_y_el_de_un_usuario_la_exige() {
		assertThat(QuotaCounter.ofOrganization(DAY, NOW).accountId()).isNull();
		assertThat(QuotaCounter.ofOrganization(DAY, NOW).scope()).isEqualTo(QuotaCounter.Scope.ORG);
		assertThatNullPointerException().isThrownBy(() -> QuotaCounter.ofUser(DAY, null, NOW));
	}

	@Test
	void reserva_ajusta_y_libera_sobre_sus_columnas_y_un_pedido_de_mas_no_cambia_nada() {
		QuotaCounter counter = QuotaCounter.ofUser(DAY, UUID.randomUUID(), NOW);
		Quota.Limits limits = new Quota.Limits(2, 100, null);
		Quota.Amount reservation = amount(1, 60, "0.5");

		assertThat(counter.reserve(reservation, limits, NOW)).isTrue();
		assertThat(counter.reserve(reservation, limits, NOW)).as("120 tokens pasan el tope").isFalse();
		assertThat(counter.counter().reserved()).isEqualTo(reservation);

		counter.settle(reservation, amount(1, 70, "0.7"), NOW);
		assertThat(counter.counter().spent()).isEqualTo(amount(1, 70, "0.7"));
		assertThat(counter.counter().reserved().tokens()).isZero();

		counter.reserve(amount(1, 30, "0"), limits, NOW);
		counter.release(amount(1, 30, "0"), NOW);
		assertThat(counter.counter().spent()).isEqualTo(amount(1, 70, "0.7"));
		assertThat(counter.counter().reserved().calls()).isZero();
	}
}
