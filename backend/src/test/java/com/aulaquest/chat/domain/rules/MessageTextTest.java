package com.aulaquest.chat.domain.rules;

import java.util.stream.Stream;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Criterios 4 y 5 en su parte pura: el largo después de normalizar y la lista de lo permitido, en cada borde. El
 * único punto que revisa un mensaje es {@link MessageText#of}; la regla se prueba rompiéndola de varias formas.
 */
class MessageTextTest {

	private static final String EMOJI = "😀"; // U+1F600, dos unidades UTF-16
	private static final String HANGUL = "한"; // U+D55C, una unidad

	private static void rechaza(String texto) {
		assertThatThrownBy(() -> MessageText.of(texto)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}

	// --- el largo, en caracteres y después de normalizar -----------------------------------------------------------

	static Stream<Arguments> unidades() {
		return Stream.of(Arguments.of("letras de un byte", "a"), Arguments.of("emojis", EMOJI),
				Arguments.of("sílabas hangul", HANGUL));
	}

	@ParameterizedTest(name = "{0}: 2.000 pasan, 2.001 no")
	@MethodSource("unidades")
	void el_largo_se_cuenta_en_caracteres(String nombre, String unidad) {
		String justo = unidad.repeat(2_000);

		assertThat(MessageText.of(justo)).isEqualTo(justo);
		rechaza(unidad.repeat(2_001));
	}

	@Test
	void los_emojis_cuentan_uno_aunque_ocupen_dos_unidades_utf16() {
		// Contar char de Java (UTF-16) rechazaría 2.000 emojis: son 4.000 unidades.
		assertThat(EMOJI.repeat(2_000).length()).isEqualTo(4_000);
		assertThat(MessageText.of(EMOJI.repeat(2_000))).hasSize(4_000);
	}

	@Test
	void el_largo_se_cuenta_despues_de_normalizar() {
		// "e" + tilde combinada son dos caracteres que NFC junta en uno: 2.000 de ellos son 4.000 antes y 2.000 después.
		String compuesto = "é".repeat(2_000);

		String guardado = MessageText.of(compuesto);

		assertThat(guardado).isEqualTo("é".repeat(2_000));
		rechaza("é".repeat(2_001));
	}

	@Test
	void un_caracter_que_nfc_alarga_cuenta_por_lo_que_se_guarda() {
		// U+0958 (devanagari QA) pasa a dos caracteres: el tope es sobre lo que llega a la columna, no sobre lo que se escribió.
		String qa = "क़";

		assertThat(MessageText.of(qa.repeat(1_000))).hasSize(2_000);
		rechaza(qa.repeat(1_001));
	}

	@Test
	void vacio_o_solo_espacios_es_400() {
		rechaza(null);
		rechaza("");
		rechaza(" ");
		rechaza("   \n  \n ");
		rechaza("\n");
		rechaza("\r\n");
	}

	@Test
	void solo_marcas_no_es_un_mensaje() {
		rechaza("́");
		rechaza("  ́̂ ");
	}

	// --- normalizar -------------------------------------------------------------------------------------------------

	@Test
	void los_saltos_de_linea_quedan_como_n() {
		assertThat(MessageText.of("uno\r\ndos\rtres\ncuatro")).isEqualTo("uno\ndos\ntres\ncuatro");
		assertThat(MessageText.of("a\r\n\r\nb")).isEqualTo("a\n\nb");
	}

	@Test
	void pasa_a_nfc_y_no_recorta() {
		assertThat(MessageText.of("  é  ")).isEqualTo("  é  ");
	}

	// --- lo que se acepta --------------------------------------------------------------------------------------------

	static Stream<String> aceptados() {
		return Stream.of(
				"<script>alert(1)</script>",
				"<b>hola</b> **negrita** [enlace](javascript:alert(1))",
				"data:text/html,<h1>x</h1>",
				"data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk",
				"hola, ¿qué tal? ¡Bien!",
				"日本語 한국어 العربية עברית Ελληνικά Русский हिन्दी",
				"👨‍👩‍👧",             // familia: emojis unidos con U+200D
				"❤️‍🔥",               // corazón con selector de variación, U+200D, fuego
				"👍🏽 🇦🇷 1️⃣",            // tono de piel, bandera, keycap
				"é ñ",                 // tildes combinadas
				"línea 1\nlínea 2",
				"precio: $5 € £ ¥ ± × ÷ ∑ ™ ©",
				"ㅤ", "⠀");              // se ven en blanco pero son letra y símbolo: la categoría no los distingue
	}

	@ParameterizedTest
	@MethodSource("aceptados")
	void acepta_y_devuelve_igual_como_texto(String texto) {
		assertThat(MessageText.of(texto)).isEqualTo(java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFC));
	}

	// --- lo que no -----------------------------------------------------------------------------------------------------

	static Stream<Arguments> rechazados() {
		return Stream.of(
				Arguments.of("NUL", "a\u0000b"),
				Arguments.of("campana", "a\u0007b"),
				Arguments.of("tabulador", "a\tb"),
				Arguments.of("escape", "a\u001Bb"),
				Arguments.of("DEL", "a\u007Fb"),
				Arguments.of("control C1 (NEL)", "a\u0085b"),
				Arguments.of("inversión de dirección U+202E", "a‮b"),
				Arguments.of("aislamiento U+2066", "a⁦b"),
				Arguments.of("marca de dirección U+200F", "a‏b"),
				Arguments.of("espacio de ancho cero U+200B", "a​b"),
				Arguments.of("no unificador U+200C", "a‌b"),
				Arguments.of("BOM U+FEFF", "﻿a"),
				Arguments.of("guion blando U+00AD", "a­b"),
				Arguments.of("separador de línea U+2028", "a b"),
				Arguments.of("separador de párrafo U+2029", "a b"),
				Arguments.of("espacio duro U+00A0", "a b"),
				Arguments.of("espacio ideográfico U+3000", "a　b"),
				Arguments.of("uso privado U+E000", "ab"),
				Arguments.of("uso privado suplementario U+F0000", "a󰀀b"),
				Arguments.of("sustituto alto suelto", "a\uD800b"),
				Arguments.of("sustituto bajo suelto", "a\uDC00b"),
				Arguments.of("sustituto alto al final", "ab\uD83D"),
				Arguments.of("sin asignar U+0378", "a͸b"),
				Arguments.of("no carácter U+FFFF", "a￿b"),
				Arguments.of("etiqueta U+E0041", "a󠁁b"),
				Arguments.of("etiqueta de cancelar U+E007F", "🏴󠁿"));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("rechazados")
	void rechaza_lo_que_no_esta_en_la_lista(String nombre, String texto) {
		rechaza(texto);
	}

	@Test
	void el_texto_con_un_caracter_prohibido_se_rechaza_en_cualquier_lugar() {
		for (String malo : new String[] {"\u0000", "‮", "​", "", "\uD800"}) {
			rechaza(malo + "hola");
			rechaza("ho" + malo + "la");
			rechaza("hola" + malo);
			rechaza("a".repeat(1_999) + malo);
		}
	}

	// --- el unificador -------------------------------------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = {"‍", "‍‍", "a‍", "‍a", "a ‍ b", "a‍ b", "a‍‍b",
			"a\n‍b", "a‍\nb"})
	void el_unificador_solo_vale_entre_dos_caracteres_que_no_son_espacio(String texto) {
		rechaza(texto);
	}

	@Test
	void el_unificador_entre_dos_caracteres_pasa() {
		assertThat(MessageText.of("a‍b")).isEqualTo("a‍b");
	}

	// --- la lista, barrida contra todo Unicode ---------------------------------------------------------------------

	@Test
	void ningun_caracter_de_control_formato_privado_o_sin_asignar_esta_en_la_lista() {
		int permitidos = 0;
		for (int punto = 0; punto <= Character.MAX_CODE_POINT; punto++) {
			if (!MessageText.isAllowed(punto)) {
				continue;
			}
			permitidos++;
			if (punto == 10) {
				continue; // el salto de línea es un control que la lista deja pasar a propósito
			}
			int tipo = Character.getType(punto);
			assertThat(tipo).as("U+%04X", punto).isNotIn((int) Character.CONTROL, (int) Character.FORMAT,
					(int) Character.PRIVATE_USE, (int) Character.SURROGATE, (int) Character.UNASSIGNED,
					(int) Character.LINE_SEPARATOR, (int) Character.PARAGRAPH_SEPARATOR);
			if (tipo == Character.SPACE_SEPARATOR) {
				assertThat(punto).as("el único espacio es U+0020").isEqualTo(' ');
			}
		}
		assertThat(permitidos).isGreaterThan(100_000);
	}
}
