package com.aulaquest.chat.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los topes de lo que entra fuera del texto del mensaje, en el largo máximo y un carácter más. */
class ChatLimitsTest {

	private static final String EMOJI = "😀";

	private static void rechaza(Runnable accion) {
		assertThatThrownBy(accion::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}

	@Test
	void el_id_propio_llega_a_80_y_no_a_81() {
		assertThat(ChatLimits.clientMessageId("a".repeat(80))).hasSize(80);
		rechaza(() -> ChatLimits.clientMessageId("a".repeat(81)));
	}

	@Test
	void sin_id_propio_es_nulo() {
		assertThat(ChatLimits.clientMessageId(null)).isNull();
		assertThat(ChatLimits.clientMessageId("")).isNull();
	}

	@Test
	void el_id_propio_acepta_uuid_ulid_y_contadores() {
		assertThat(ChatLimits.clientMessageId("7f3c1f64-3a2b-4c5d-9e8f-0123456789ab")).isNotNull();
		assertThat(ChatLimits.clientMessageId("01ARZ3NDEKTSV4RRFFQ69G5FAV")).isNotNull();
		assertThat(ChatLimits.clientMessageId("web:2026-12-21T12.00_7")).isNotNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {" ", "a b", "a\n", "a/b", "a<b", "ñ", "a\u0000", "a😀", "'; DROP", "a​b"})
	void el_id_propio_solo_lleva_lo_de_la_lista(String id) {
		rechaza(() -> ChatLimits.clientMessageId(id));
	}

	@Test
	void el_motivo_y_las_notas_llegan_a_500_con_emojis() {
		assertThat(ChatLimits.reason(EMOJI.repeat(500))).isEqualTo(EMOJI.repeat(500));
		rechaza(() -> ChatLimits.reason(EMOJI.repeat(501)));
		assertThat(ChatLimits.notes("ñ".repeat(500))).hasSize(500);
		rechaza(() -> ChatLimits.notes("ñ".repeat(501)));
	}

	@Test
	void el_motivo_y_las_notas_son_obligatorios_y_se_recortan() {
		rechaza(() -> ChatLimits.reason(null));
		rechaza(() -> ChatLimits.reason("   "));
		rechaza(() -> ChatLimits.notes(""));
		assertThat(ChatLimits.reason("  spam  ")).isEqualTo("spam");
	}

	@Test
	void el_comentario_es_opcional_y_llega_a_500() {
		assertThat(ChatLimits.comment(null)).isNull();
		assertThat(ChatLimits.comment("   ")).isNull();
		assertThat(ChatLimits.comment("한".repeat(500))).hasSize(500);
		rechaza(() -> ChatLimits.comment("한".repeat(501)));
	}

	@Test
	void un_caracter_de_control_o_nul_no_entra_en_ningun_texto() {
		rechaza(() -> ChatLimits.reason("a\u0000b"));
		rechaza(() -> ChatLimits.notes("a\u0007b"));
		rechaza(() -> ChatLimits.comment("a\u001Bb"));
		assertThat(ChatLimits.comment("a\nb")).isEqualTo("a\nb");
	}

	/**
	 * Hallazgo 6 de la revisión: el motivo, el comentario y las notas pasan por la misma lista de lo permitido que el
	 * mensaje. Lo que invierte o esconde texto, el uso privado y un sustituto suelto (que la base guardaba como
	 * {@code ?}) son 400 en los tres.
	 */
	@ParameterizedTest
	@ValueSource(strings = {"a‮b", "a​b", "a⁦b", "ab", "a\uD800b", "a\uDC00b", "a\tb", "a b",
			"a b", "‍", "á‍"})
	void lo_que_no_esta_en_la_lista_no_entra_en_el_motivo_el_comentario_ni_las_notas(String texto) {
		rechaza(() -> ChatLimits.reason(texto));
		rechaza(() -> ChatLimits.comment(texto));
		rechaza(() -> ChatLimits.notes(texto));
	}

	@Test
	void el_motivo_el_comentario_y_las_notas_aceptan_lo_mismo_que_el_mensaje_y_se_normalizan() {
		String texto = "Spam <script>alert(1)</script> 👩‍💻 مرحبا\r\nsegunda línea";
		assertThat(ChatLimits.reason(texto)).isEqualTo(MessageText.of(texto));
		assertThat(ChatLimits.comment(texto)).isEqualTo(MessageText.of(texto));
		assertThat(ChatLimits.notes("  café  ")).isEqualTo("café");
		// Solo marcas no es "algo escrito".
		rechaza(() -> ChatLimits.notes("́́"));
	}
}
