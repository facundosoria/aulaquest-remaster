package com.aulaquest.roadmap.domain.rules;

import java.util.LinkedHashMap;
import java.util.Map;

import com.aulaquest.roadmap.domain.rules.LevelCurve.Level;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La curva del criterio 19 y la de fábrica de {@code PAR-09}. */
class LevelCurveTest {

	private final LevelCurve curve = LevelCurve.of(Map.of("level_1", 0, "level_2", 100, "level_3", 300));

	@Test
	void con_99_es_nivel_1() {
		assertThat(curve.levelFor(99)).isEqualTo(new Level(1, 0, 100L, 1L, false));
	}

	@Test
	void con_100_es_nivel_2_con_300_para_el_siguiente() {
		assertThat(curve.levelFor(100)).isEqualTo(new Level(2, 100, 300L, 200L, false));
	}

	@Test
	void con_300_es_nivel_3_y_sin_siguiente() {
		assertThat(curve.levelFor(300)).isEqualTo(new Level(3, 300, null, null, true));
		assertThat(curve.levelFor(1_000_000)).isEqualTo(new Level(3, 300, null, null, true));
	}

	@Test
	void con_cero_es_nivel_1() {
		assertThat(curve.levelFor(0).level()).isEqualTo(1);
	}

	@Test
	void el_nivel_sale_del_numero_de_la_clave_y_no_de_su_orden() {
		Map<String, Object> unordered = new LinkedHashMap<>();
		for (int level = 10; level >= 1; level--) {
			unordered.put("level_" + level, (level - 1) * 1000);
		}
		LevelCurve ten = LevelCurve.of(unordered);

		assertThat(ten.levelFor(9_000)).isEqualTo(new Level(10, 9_000, null, null, true));
		assertThat(ten.levelFor(1_999).level()).isEqualTo(2);
	}

	@Test
	void una_curva_rota_es_un_error_de_programacion() {
		assertThatThrownBy(() -> LevelCurve.of(Map.of())).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> LevelCurve.of(Map.of("level_1", 10))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> LevelCurve.of(Map.of("level_1", 0, "level_3", 10))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> LevelCurve.of(Map.of("level_1", 0, "level_2", 0))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> LevelCurve.of(Map.of("nivel_1", 0))).isInstanceOf(IllegalStateException.class);
	}
}
