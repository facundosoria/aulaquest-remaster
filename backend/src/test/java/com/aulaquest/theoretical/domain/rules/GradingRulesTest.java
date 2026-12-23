package com.aulaquest.theoretical.domain.rules;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Qué entra en un guardado del docente (criterios 8 y 9). */
class GradingRulesTest {

	private static final Map<Integer, BigDecimal> ABIERTAS = Map.of(2, new BigDecimal("25.00"), 3, new BigDecimal("25.00"));

	@Test
	void con_cero_el_maximo_y_2000_en_hangul_pasa_y_la_devolucion_en_blanco_no_queda() {
		Map<Integer, GradingRules.Mark> marks = GradingRules.check(
				List.of(puntaje("2", "0", "  "), puntaje("3.0", "25.000", " " + "한".repeat(2_000) + " ")), ABIERTAS);

		assertThat(marks.get(2).feedback()).isNull();
		assertThat(marks.get(3).feedback()).isEqualTo("한".repeat(2_000));
		assertThat(marks.get(3).sameAs(new BigDecimal("25"), "한".repeat(2_000))).isTrue();
		assertThat(marks.get(3).sameAs(new BigDecimal("24.99"), "한".repeat(2_000))).isFalse();
		assertThat(marks.get(3).sameAs(new BigDecimal("25"), null)).isFalse();
		assertThat(marks.get(2).sameAs(null, null)).isFalse();
	}

	@Test
	void lo_que_sobra_falta_o_no_entra_es_400() {
		GradingRules.Score dos = puntaje("2", "1", null);
		GradingRules.Score tres = puntaje("3", "1", null);
		for (List<GradingRules.Score> malo : Arrays.asList(null, List.<GradingRules.Score>of(), List.of(dos),
				List.of(dos, tres, puntaje("1", "1", null)), List.of(dos, dos, tres), Arrays.asList(dos, tres, null),
				List.of(puntaje("2", "-0.01", null), tres), List.of(puntaje("2", "25.01", null), tres),
				List.of(puntaje("2", "1.001", null), tres), List.of(puntaje("2.5", "1", null), tres),
				List.of(puntaje(null, "1", null), tres), List.of(puntaje("2", null, null), tres),
				List.of(puntaje("2", "1", "a".repeat(2_001)), tres))) {
			assertThatThrownBy(() -> GradingRules.check(malo, ABIERTAS)).isInstanceOfSatisfying(ProblemException.class,
					e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
		}
	}

	private static GradingRules.Score puntaje(String posicion, String puntos, String devolucion) {
		return new GradingRules.Score(posicion == null ? null : new BigDecimal(posicion),
				puntos == null ? null : new BigDecimal(puntos), devolucion);
	}
}
