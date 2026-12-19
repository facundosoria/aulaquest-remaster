package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.identity.domain.OneTimeToken.Purpose;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OneTimeTokenTest {

	private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

	@Test
	void el_enlace_para_recuperar_la_clave_vale_quince_minutos() {
		OneTimeToken token = token();

		assertThat(token.isUsable(Purpose.PASSWORD_RESET, NOW.plusSeconds(899))).isTrue();
		assertThat(token.isUsable(Purpose.PASSWORD_RESET, NOW.plusSeconds(900))).isFalse();
	}

	@Test
	void una_vez_usado_no_sirve_mas() {
		OneTimeToken token = token();

		token.use(NOW.plusSeconds(10));

		assertThat(token.isUsable(Purpose.PASSWORD_RESET, NOW.plusSeconds(11))).isFalse();
	}

	private static OneTimeToken token() {
		return new OneTimeToken(UUID.randomUUID(), UUID.randomUUID(), Purpose.PASSWORD_RESET,
				SecretToken.newValue(), NOW);
	}
}
