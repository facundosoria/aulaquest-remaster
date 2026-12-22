package com.aulaquest.platform.spi.mail;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los topes de un correo son los de las columnas de la bandeja de salida: en el largo máximo entra, uno más no. */
class MailTest {

	@Test
	void el_destinatario_llega_a_320_y_no_mas() {
		assertThat(new Mail("a".repeat(320), "Asunto", "Texto").to()).hasSize(320);
		assertThatThrownBy(() -> new Mail("a".repeat(321), "Asunto", "Texto")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void el_asunto_llega_a_200_y_no_mas() {
		assertThat(new Mail("a@aulaquest.test", "s".repeat(200), "Texto").subject()).hasSize(200);
		assertThatThrownBy(() -> new Mail("a@aulaquest.test", "s".repeat(201), "Texto"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void el_texto_llega_a_20000_y_no_mas() {
		assertThat(new Mail("a@aulaquest.test", "Asunto", "t".repeat(20_000)).text()).hasSize(20_000);
		assertThatThrownBy(() -> new Mail("a@aulaquest.test", "Asunto", "t".repeat(20_001)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void se_cuentan_caracteres_y_no_unidades_de_utf16() {
		// 200 emojis son 400 unidades de UTF-16 y 200 caracteres para PostgreSQL.
		assertThat(new Mail("a@aulaquest.test", "😀".repeat(200), "Texto").subject()).hasSize(400);
		assertThatThrownBy(() -> new Mail("a@aulaquest.test", "😀".repeat(201), "Texto"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void sin_destinatario_asunto_o_texto_no_hay_correo() {
		assertThatThrownBy(() -> new Mail(null, "Asunto", "Texto")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Mail("a@aulaquest.test", " ", "Texto")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Mail("a@aulaquest.test", "Asunto", "")).isInstanceOf(IllegalArgumentException.class);
	}
}
