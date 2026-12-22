package com.aulaquest.ai.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class ReservaDeEntradaTest {

	/** Lo que no es ASCII se reserva a un token por byte, por encima de la estimación por caracteres. */
	@Test
	void los_caracteres_de_varios_bytes_no_quedan_cortos() {
		assertThat(reserva("abcdef", "")).isEqualTo(2);
		// 2 caracteres ASCII y, con 2, 3 y 4 bytes, una ñ, un ideograma y un emoji.
		String text = "ñ中\uD83D\uDE00";
		assertThat(reserva("ab", text)).isEqualTo(2 + 2 + 3 + 4);
	}

	private static long reserva(String instruction, String text) {
		return Quota.reservedInputTokens(new PromptAssembler.Prompt(instruction,
				List.of(new PromptMessage(PromptMessage.Role.PERSON, text))));
	}
}
