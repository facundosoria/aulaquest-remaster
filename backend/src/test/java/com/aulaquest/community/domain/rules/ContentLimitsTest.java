package com.aulaquest.community.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La parte pura del criterio 4 (y los topes de los criterios 3, 7, 15, 17 y 18): los bordes de cada texto. */
class ContentLimitsTest {

	@Test
	void el_titulo_de_una_publicacion_va_de_10_a_255() {
		assertThat(ContentLimits.postTitle("a".repeat(10))).hasSize(10);
		assertThat(ContentLimits.postTitle("a".repeat(255))).hasSize(255);
		assertValidation(() -> ContentLimits.postTitle("a".repeat(9)));
		assertValidation(() -> ContentLimits.postTitle("a".repeat(256)));
	}

	@Test
	void el_titulo_se_recorta_antes_de_contar() {
		assertThat(ContentLimits.postTitle("  " + "a".repeat(10) + "  ")).isEqualTo("a".repeat(10));
		assertValidation(() -> ContentLimits.postTitle("  " + "a".repeat(9) + "  "));
		assertThat(ContentLimits.postTitle(" " + "a".repeat(255) + " ")).hasSize(255);
	}

	@Test
	void el_titulo_cuenta_caracteres_y_no_unidades_de_utf16() {
		assertThat(ContentLimits.postTitle("😀".repeat(255))).hasSize(510);
		assertValidation(() -> ContentLimits.postTitle("😀".repeat(256)));
		assertThat(ContentLimits.postTitle("한".repeat(255))).hasSize(255);
		assertValidation(() -> ContentLimits.postTitle("😀".repeat(9)));
	}

	@Test
	void el_cuerpo_llega_a_30000_y_no_mas_tambien_con_emojis() {
		assertThat(ContentLimits.body("a".repeat(30_000))).hasSize(30_000);
		assertValidation(() -> ContentLimits.body("a".repeat(30_001)));
		// 30.000 emojis son 60.000 unidades de UTF-16 y 30.000 caracteres para PostgreSQL.
		assertThat(ContentLimits.body("😀".repeat(30_000))).hasSize(60_000);
		assertValidation(() -> ContentLimits.body("😀".repeat(30_001)));
	}

	@Test
	void el_cuerpo_se_guarda_como_lo_escribio_el_autor() {
		assertThat(ContentLimits.body("  hola\n")).isEqualTo("  hola\n");
	}

	@Test
	void sin_nada_escrito_o_con_nul_es_400() {
		assertValidation(() -> ContentLimits.body(null));
		assertValidation(() -> ContentLimits.body(" \n\t "));
		assertValidation(() -> ContentLimits.body("a\0b"));
		assertValidation(() -> ContentLimits.postTitle("a\0" + "b".repeat(20)));
		assertValidation(() -> ContentLimits.comment("\0"));
		assertValidation(() -> ContentLimits.forumDescription("a\0"));
		assertValidation(() -> ContentLimits.requiredReason("a\0"));
	}

	@Test
	void el_comentario_llega_a_1000() {
		assertThat(ContentLimits.comment("a".repeat(1_000))).hasSize(1_000);
		assertValidation(() -> ContentLimits.comment("a".repeat(1_001)));
		assertThat(ContentLimits.comment("😀".repeat(1_000))).hasSize(2_000);
		assertValidation(() -> ContentLimits.comment("😀".repeat(1_001)));
	}

	@Test
	void el_foro_va_de_1_a_150_con_descripcion_de_hasta_400() {
		assertThat(ContentLimits.forumTitle("a")).isEqualTo("a");
		assertThat(ContentLimits.forumTitle("a".repeat(150))).hasSize(150);
		assertValidation(() -> ContentLimits.forumTitle("a".repeat(151)));
		assertValidation(() -> ContentLimits.forumTitle("  "));
		assertThat(ContentLimits.forumDescription("a".repeat(400))).hasSize(400);
		assertValidation(() -> ContentLimits.forumDescription("a".repeat(401)));
		assertThat(ContentLimits.forumDescription("  ")).isNull();
		assertThat(ContentLimits.forumDescription(null)).isNull();
	}

	@Test
	void el_motivo_y_las_notas_van_de_1_a_500() {
		assertThat(ContentLimits.requiredReason(" spam ")).isEqualTo("spam");
		assertThat(ContentLimits.requiredReason("a".repeat(500))).hasSize(500);
		assertValidation(() -> ContentLimits.requiredReason("a".repeat(501)));
		assertValidation(() -> ContentLimits.requiredReason(null));
		assertValidation(() -> ContentLimits.requiredReason(" "));
		assertThat(ContentLimits.notes("a".repeat(500))).hasSize(500);
		assertValidation(() -> ContentLimits.notes("a".repeat(501)));
		assertValidation(() -> ContentLimits.notes(""));
	}

	@Test
	void el_motivo_opcional_y_la_descripcion_del_reporte_llegan_a_500() {
		assertThat(ContentLimits.optionalReason(null)).isNull();
		assertThat(ContentLimits.optionalReason("a".repeat(500))).hasSize(500);
		assertValidation(() -> ContentLimits.optionalReason("a".repeat(501)));
		assertThat(ContentLimits.reportDescription("  ")).isNull();
		assertThat(ContentLimits.reportDescription("a".repeat(500))).hasSize(500);
		assertValidation(() -> ContentLimits.reportDescription("a".repeat(501)));
		assertThat(ContentLimits.reportDescription("😀".repeat(500))).hasSize(1_000);
		assertValidation(() -> ContentLimits.reportDescription("😀".repeat(501)));
	}

	private static void assertValidation(Runnable action) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
