package com.aulaquest.roadmap.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los topes del criterio 2, en sus bordes y con caracteres de más de un byte. */
class RoadmapLimitsTest {

	@Test
	void el_nombre_de_una_seccion_va_de_3_a_80_tambien_en_hangul() {
		assertThat(RoadmapLimits.sectionName("abc")).isEqualTo("abc");
		assertThat(RoadmapLimits.sectionName("a".repeat(80))).hasSize(80);
		assertThat(RoadmapLimits.sectionName("한".repeat(80))).hasSize(80);
		assertInvalid(() -> RoadmapLimits.sectionName("ab"));
		assertInvalid(() -> RoadmapLimits.sectionName("a".repeat(81)));
		assertInvalid(() -> RoadmapLimits.sectionName("한".repeat(81)));
		assertInvalid(() -> RoadmapLimits.sectionName("한한"));
	}

	@Test
	void los_textos_se_recortan_antes_de_contar_y_cuentan_caracteres() {
		assertThat(RoadmapLimits.sectionName("  Unidad 1  ")).isEqualTo("Unidad 1");
		assertInvalid(() -> RoadmapLimits.sectionName("  ab  "));
		// 80 emojis son 160 unidades de UTF-16 y 80 caracteres para PostgreSQL.
		assertThat(RoadmapLimits.sectionName("😀".repeat(80))).hasSize(160);
		assertInvalid(() -> RoadmapLimits.sectionName("😀".repeat(81)));
		assertInvalid(() -> RoadmapLimits.sectionName(null));
		assertInvalid(() -> RoadmapLimits.sectionName("   "));
		assertInvalid(() -> RoadmapLimits.sectionName("ab\0c"));
	}

	@Test
	void el_titulo_de_un_nodo_va_de_2_a_80() {
		assertThat(RoadmapLimits.nodeTitle("ab")).isEqualTo("ab");
		assertThat(RoadmapLimits.nodeTitle("한".repeat(80))).hasSize(80);
		assertInvalid(() -> RoadmapLimits.nodeTitle("a"));
		assertInvalid(() -> RoadmapLimits.nodeTitle("한".repeat(81)));
	}

	@Test
	void la_descripcion_llega_a_2000_y_vacia_es_sin_descripcion() {
		assertThat(RoadmapLimits.description("한".repeat(2_000))).hasSize(2_000);
		assertInvalid(() -> RoadmapLimits.description("a".repeat(2_001)));
		assertThat(RoadmapLimits.description("  ")).isNull();
		assertThat(RoadmapLimits.description(null)).isNull();
	}

	@Test
	void el_enlace_es_http_o_https_con_host_y_llega_a_2000() {
		String longest = "https://example.org/" + "a".repeat(2_000 - "https://example.org/".length());
		assertThat(RoadmapLimits.resourceUrl(longest)).hasSize(2_000);
		assertInvalid(() -> RoadmapLimits.resourceUrl(longest + "a"));
		assertThat(RoadmapLimits.resourceUrl("http://example.org")).isEqualTo("http://example.org");
		assertThat(RoadmapLimits.resourceUrl("HTTPS://example.org/x?y=1#z")).isEqualTo("HTTPS://example.org/x?y=1#z");
		assertThat(RoadmapLimits.resourceUrl(" ")).isNull();
	}

	@Test
	void el_enlace_no_acepta_otro_esquema_ni_sin_esquema_ni_sin_host() {
		assertInvalid(() -> RoadmapLimits.resourceUrl("javascript:alert(1)"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("JavaScript://example.org/%0aalert(1)"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("data:text/html,<script>alert(1)</script>"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("//example.org/x"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("example.org/x"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("https:"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("https:example.org"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("https:///solo-camino"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("ftp://example.org/x"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("https://exa mple.org"));
		assertInvalid(() -> RoadmapLimits.resourceUrl("file:///etc/passwd"));
	}

	@Test
	void la_posicion_va_de_0_a_999() {
		assertThat(RoadmapLimits.position(0)).isZero();
		assertThat(RoadmapLimits.position(999)).isEqualTo(999);
		assertInvalid(() -> RoadmapLimits.position(-1));
		assertInvalid(() -> RoadmapLimits.position(1_000));
		assertInvalid(() -> RoadmapLimits.position(null));
	}

	@Test
	void hasta_50_secciones_y_500_nodos() {
		RoadmapLimits.roomForSection(49);
		assertInvalid(() -> RoadmapLimits.roomForSection(50));
		RoadmapLimits.roomForNode(499);
		assertInvalid(() -> RoadmapLimits.roomForNode(500));
	}

	private static void assertInvalid(Executable call) {
		assertThatThrownBy(call::execute).isInstanceOfSatisfying(ProblemException.class,
				problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
