package com.aulaquest.theoretical.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.theoretical.domain.rules.CompositionRules.Entry;
import com.aulaquest.theoretical.domain.rules.CompositionRules.Pool;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Suma 100 con el desvío, grupos, repetidas y topes (criterio 6). */
class CompositionRulesTest {

	@Test
	void cuatro_de_25_y_tres_tercios_con_dos_decimales_suman_100() {
		CompositionRules.check(fijas("25", "25", "25", "25"), List.of());
		CompositionRules.check(fijas("33.33", "33.33", "33.34"), List.of());
		CompositionRules.check(fijas("33.33", "33.33", "33.33"), List.of());
		rechaza(fijas("33", "33", "33"), List.of());
		rechaza(fijas("25", "25", "25", "24"), List.of());
		rechaza(fijas("50", "50.02"), List.of());
		assertThat(CompositionRules.tolerance(3)).isEqualByComparingTo("0.015");
		assertThat(CompositionRules.tolerance(40)).isEqualByComparingTo("0.05");
	}

	@Test
	void cada_entrada_vale_mas_de_0_y_hasta_100_con_dos_decimales_y_no_se_repite() {
		CompositionRules.check(fijas("100"), List.of());
		rechaza(fijas("100.01"), List.of());
		rechaza(fijas("0", "100"), List.of());
		rechaza(fijas("50.005", "49.995"), List.of());
		UUID misma = UUID.randomUUID();
		rechaza(List.of(new Entry(misma, new BigDecimal("50"), null), new Entry(misma, new BigDecimal("50"), null)), List.of());
	}

	@Test
	void un_grupo_tiene_mas_preguntas_que_las_que_sortea_y_valen_lo_mismo() {
		List<Entry> entradas = new ArrayList<>(fijas("25", "25"));
		entradas.addAll(grupo("g", "25", 4));
		CompositionRules.check(entradas, List.of(new Pool("g", 2)));

		List<Entry> justas = new ArrayList<>(fijas("50"));
		justas.addAll(grupo("g", "25", 2));
		rechaza(justas, List.of(new Pool("g", 2)));

		List<Entry> distintas = new ArrayList<>(fijas("50"));
		distintas.addAll(grupo("g", "25", 2));
		distintas.add(new Entry(UUID.randomUUID(), new BigDecimal("20"), "g"));
		rechaza(distintas, List.of(new Pool("g", 2)));

		rechaza(grupo("otro", "50", 3), List.of(new Pool("g", 2)));
		rechaza(entradas, List.of(new Pool("g", 0)));
		rechaza(entradas, List.of(new Pool("G", 2)));
		rechaza(entradas, List.of(new Pool("g", 2), new Pool("g", 1)));
	}

	@Test
	void hasta_100_entradas_y_20_grupos() {
		CompositionRules.check(IntStream.range(0, 100).mapToObj(i -> new Entry(UUID.randomUUID(), BigDecimal.ONE, null))
				.toList(), List.of());
		rechaza(IntStream.range(0, 101).mapToObj(i -> new Entry(UUID.randomUUID(), BigDecimal.ONE, null)).toList(),
				List.of());
		rechaza(List.of(), List.of());

		List<Entry> veinte = new ArrayList<>();
		List<Pool> grupos = new ArrayList<>();
		for (int g = 0; g < 21; g++) {
			grupos.add(new Pool("g" + g, 1));
			veinte.addAll(grupo("g" + g, "5", 2));
		}
		rechaza(veinte.subList(0, 42), grupos);
		CompositionRules.check(veinte.subList(0, 40), grupos.subList(0, 20));
	}

	private static List<Entry> fijas(String... puntos) {
		return java.util.Arrays.stream(puntos).map(p -> new Entry(UUID.randomUUID(), new BigDecimal(p), null)).toList();
	}

	private static List<Entry> grupo(String clave, String puntos, int cuantas) {
		return IntStream.range(0, cuantas).mapToObj(i -> new Entry(UUID.randomUUID(), new BigDecimal(puntos), clave))
				.toList();
	}

	private static void rechaza(List<Entry> entradas, List<Pool> grupos) {
		assertThatThrownBy(() -> CompositionRules.check(entradas, grupos)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
