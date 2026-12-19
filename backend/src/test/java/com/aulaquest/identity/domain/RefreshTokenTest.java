package com.aulaquest.identity.domain;

import java.time.Duration;
import java.time.Instant;

import com.aulaquest.identity.domain.RefreshToken.Use;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RefreshTokenTest {

	private static final Duration GRACE = Duration.ofSeconds(30);
	private static final Instant USED_AT = Instant.parse("2026-12-19T10:00:00Z");

	@Test
	void un_token_sin_usar_se_acepta() {
		assertThat(Use.of(null, USED_AT, GRACE)).isEqualTo(Use.FIRST);
	}

	@Test
	void un_token_ya_usado_se_acepta_de_nuevo_hasta_el_fin_de_la_gracia() {
		assertThat(Use.of(USED_AT, USED_AT.plusSeconds(1), GRACE)).isEqualTo(Use.WITHIN_GRACE);
		assertThat(Use.of(USED_AT, USED_AT.plus(GRACE), GRACE)).isEqualTo(Use.WITHIN_GRACE);
	}

	@Test
	void pasada_la_gracia_un_token_ya_usado_es_reuso() {
		assertThat(Use.of(USED_AT, USED_AT.plus(GRACE).plusMillis(1), GRACE)).isEqualTo(Use.REUSE);
	}

	@Test
	void cada_token_nuevo_es_distinto_y_no_se_guarda_en_claro() {
		String token = RefreshToken.newPlainToken();

		assertThat(RefreshToken.newPlainToken()).isNotEqualTo(token);
		assertThat(RefreshToken.hash(token)).hasSize(64).isNotEqualTo(token).isEqualTo(RefreshToken.hash(token));
	}
}
