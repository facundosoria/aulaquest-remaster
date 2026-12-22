package com.aulaquest.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TutorMessageTest {

	private static TutorMessage message(String text) {
		return new TutorMessage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), TutorMessage.Role.STUDENT,
				text, Instant.parse("2026-12-21T10:00:00Z"));
	}

	@Test
	void ocho_mil_caracteres_de_cuatro_bytes_entran_y_uno_mas_no() {
		String full = "\uD835\uDC00".repeat(TutorMessage.MAX_TEXT);

		assertThat(message(full).text()).isEqualTo(full);
		assertThatIllegalArgumentException().isThrownBy(() -> message(full + "a"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "a\u0000b", "a\uD800", "\uDC00" })
	void vacio_o_con_algo_que_la_base_no_guarda_no_entra(String text) {
		assertThatIllegalArgumentException().isThrownBy(() -> message(text));
	}
}
