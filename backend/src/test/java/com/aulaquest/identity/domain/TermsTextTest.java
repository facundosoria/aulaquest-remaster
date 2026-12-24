package com.aulaquest.identity.domain;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TermsTextTest {

	@Test
	void el_texto_queda_como_llego_con_saltos_tabulaciones_tildes_y_emojis() {
		String text = "  Texto de prueba\r\nCanción\tñandú 🙂\n\n";

		assertThat(TermsText.content(text)).isEqualTo(text);
		assertThat(TermsText.summary(text)).isEqualTo(text);
		assertThat(TermsText.summary(" \n ")).isNull();
		assertThat(TermsText.summary(null)).isNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   ", "\n\t", "a\u0007b", "a\u007Fb", "a\u0085b", "a\u000Bb", "a\rb", "a\r"})
	void vacio_o_con_un_caracter_de_control_no_entra(String text) {
		assertThatThrownBy(() -> TermsText.content(text)).isInstanceOf(ProblemException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"\u200B", "\u00A0", "\u00A0\u200B \n\u2060\uFEFF", "\u3000\u2007", "\u3164\u115F", "\u2800",
			"\u200D\u0301"})
	void un_texto_o_un_resumen_que_no_se_ve_no_entra(String text) {
		assertThatThrownBy(() -> TermsText.content(text)).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> TermsText.summary(text)).isInstanceOf(ProblemException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"a\u202Ab", "a\u202Bb", "a\u202Cb", "a\u202Db", "a\u202Eb", "a\u2066b", "a\u2067b", "a\u2068b",
			"a\u2069b"})
	void los_caracteres_que_invierten_la_lectura_no_entran(String text) {
		assertThatThrownBy(() -> TermsText.content(text)).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> TermsText.summary(text)).isInstanceOf(ProblemException.class);
	}

	@Test
	void los_largos_se_cuentan_en_caracteres_y_entran_justos() {
		String emojis = "🙂".repeat(TermsText.MAX_CONTENT);

		assertThat(TermsText.content(emojis)).isEqualTo(emojis);
		assertThatThrownBy(() -> TermsText.content(emojis + "a")).isInstanceOf(ProblemException.class);
		assertThat(TermsText.summary("a".repeat(TermsText.MAX_SUMMARY))).hasSize(TermsText.MAX_SUMMARY);
		assertThatThrownBy(() -> TermsText.summary("a".repeat(TermsText.MAX_SUMMARY + 1)))
				.isInstanceOf(ProblemException.class);
	}

	@Test
	void el_plazo_va_de_7_a_90_dias_y_sin_decirlo_es_15() {
		assertThat(TermsText.graceDays(null)).isEqualTo(15);
		assertThat(TermsText.graceDays(7)).isEqualTo(7);
		assertThat(TermsText.graceDays(90)).isEqualTo(90);
		assertThatThrownBy(() -> TermsText.graceDays(6)).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> TermsText.graceDays(91)).isInstanceOf(ProblemException.class);
	}
}
