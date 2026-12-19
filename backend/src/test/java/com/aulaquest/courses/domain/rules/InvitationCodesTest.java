package com.aulaquest.courses.domain.rules;

import java.util.HashSet;
import java.util.Set;
import java.util.SplittableRandom;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class InvitationCodesTest {

	@Test
	void el_generado_tiene_diez_caracteres_del_alfabeto_sin_los_que_se_confunden() {
		SplittableRandom random = new SplittableRandom(42);
		Set<String> codes = new HashSet<>();
		for (int i = 0; i < 1_000; i++) {
			String code = InvitationCodes.generate(random);
			assertThat(code).hasSize(10).matches("[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{10}");
			assertThat(code).doesNotContain("I", "O", "0", "1");
			// Un generado siempre vale como código: se guarda y se busca igual que uno propio.
			assertThat(InvitationCodes.normalize(code)).contains(code);
			codes.add(code);
		}
		assertThat(codes).hasSize(1_000);
	}

	@Test
	void el_generado_usa_todo_el_alfabeto() {
		SplittableRandom random = new SplittableRandom(7);
		Set<Character> seen = new HashSet<>();
		for (int i = 0; i < 1_000; i++) {
			InvitationCodes.generate(random).chars().forEach(c -> seen.add((char) c));
		}
		assertThat(seen).hasSize(InvitationCodes.ALPHABET.length());
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"ingles-2027           | INGLES-2027",
			"INGLES-2027           | INGLES-2027",
			"  ingles-2027  	   | INGLES-2027",
			"a                     | A",
			"x_1                   | X_1",
			"abcdefghij0123456789  | ABCDEFGHIJ0123456789",
	})
	void uno_propio_se_guarda_en_mayusculas_y_sin_espacios_alrededor(String raw, String stored) {
		assertThat(InvitationCodes.normalize(raw)).contains(stored);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {
			"", "   ",
			"ñandú", "ingles-ñ", "código", "ıngles", "ＡＢＣ", "١٢٣",
			"ingles 2027", "ingles.2027", "ingles/2027", "ingles+2027", "ingles%20", "a'b", "a\"b", "<script>",
			"ab\nc", "a\u0000b", "a​b", "ab\tc",
			"abcdefghij01234567890",
	})
	void uno_que_no_es_de_la_lista_de_lo_permitido_no_vale(String raw) {
		assertThat(InvitationCodes.normalize(raw)).isEmpty();
	}
}
