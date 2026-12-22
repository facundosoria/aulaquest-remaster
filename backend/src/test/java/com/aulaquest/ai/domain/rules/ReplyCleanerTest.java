package com.aulaquest.ai.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ReplyCleanerTest {

	@Test
	void el_html_y_el_markdown_quedan_como_texto() {
		String reply = "<script>alert(1)</script> <img src=x onerror=a()> [x](javascript:a) $+^|~";

		assertThat(ReplyCleaner.clean(reply)).contains(new ReplyCleaner.Cleaned(reply, false));
	}

	@Test
	void quedan_letras_marcas_numeros_signos_espacios_saltos_y_tabulaciones() {
		String reply = "Árbol e\u0301 ½ «¿qué?»\n\t→ 🙂 ❤\uFE0F\u00A0fin";

		assertThat(ReplyCleaner.clean(reply)).contains(new ReplyCleaner.Cleaned(reply, false));
	}

	@ParameterizedTest
	@ValueSource(ints = {
			// Controles.
			0x0000, 0x0007, 0x000B, 0x000C, 0x000D, 0x001B, 0x007F, 0x0085, 0x009B,
			// Formato: dirección del texto, ancho cero, guion blando, etiquetas.
			0x202A, 0x202E, 0x2066, 0x2069, 0x200B, 0x200C, 0x200D, 0x200E, 0x2060, 0xFEFF, 0x00AD, 0x180E, 0xE0001,
			0xE0041,
			// Separadores de línea y de párrafo, uso privado, sin asignar, no carácter y sustituto suelto.
			0x2028, 0x2029, 0xE000, 0x0378, 0xFFFE, 0xD800, 0xDC00,
			// Invisibles que son letra o marca.
			0x034F, 0x115F, 0x1160, 0x3164, 0xFFA0, 0xE0100,
	})
	void se_descarta(int code) {
		String reply = "a" + Character.toString(code) + "b";

		assertThat(ReplyCleaner.clean(reply)).contains(new ReplyCleaner.Cleaned("ab", false));
	}

	@Test
	void ocho_mil_entran_y_uno_mas_se_corta_sin_partir_un_caracter() {
		String full = "\uD835\uDC00".repeat(ReplyCleaner.MAX_LENGTH);

		assertThat(ReplyCleaner.clean(full)).contains(new ReplyCleaner.Cleaned(full, false));
		assertThat(ReplyCleaner.clean(full + "b")).contains(new ReplyCleaner.Cleaned(full, true));
		// Lo descartado no ocupa lugar.
		assertThat(ReplyCleaner.clean(full + "\u200B\r")).contains(new ReplyCleaner.Cleaned(full, false));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " \n\t", "\u00A0\u3000", "\u200B\u202E\u0000", "\u0301\uFE0F", "\u3164" })
	void lo_que_queda_sin_nada_para_leer_es_vacio(String reply) {
		assertThat(ReplyCleaner.clean(reply)).isEmpty();
	}
}
