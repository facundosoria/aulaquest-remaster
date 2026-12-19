package com.aulaquest.theoretical.domain.rules;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import com.aulaquest.theoretical.domain.rules.Draw.Candidate;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** El sorteo con semilla fija (criterios 10 y 11). */
class DrawTest {

	private static RandomGenerator semilla(long seed) {
		return RandomGeneratorFactory.of("L64X128MixRandom").create(seed);
	}

	@Test
	void con_semilla_fija_mil_mezclas_de_ordenar_nunca_dan_el_orden_correcto() {
		RandomGenerator random = semilla(42);
		for (List<String> correcto : List.of(List.of("a", "b"), List.of("a", "b", "c"), List.of("a", "b", "c", "d"))) {
			for (int i = 0; i < 1_000; i++) {
				List<String> mezcla = Draw.neverCorrect(correcto, random);
				assertThat(mezcla).isNotEqualTo(correcto).containsExactlyInAnyOrderElementsOf(correcto);
			}
		}
	}

	@Test
	void un_grupo_que_sortea_2_de_4_y_dos_fijas_dan_4_preguntas_distintas_y_las_sorteadas_son_del_grupo() {
		List<Candidate> entradas = List.of(new Candidate(1, null), new Candidate(2, "g"), new Candidate(3, "g"),
				new Candidate(4, null), new Candidate(5, "g"), new Candidate(6, "g"));
		RandomGenerator random = semilla(7);
		Set<List<Integer>> distintos = new HashSet<>();
		for (int i = 0; i < 200; i++) {
			List<Integer> elegidas = Draw.questions(entradas, Map.of("g", 2), false, random);
			assertThat(elegidas).hasSize(4).doesNotHaveDuplicates().contains(1, 4).isSorted();
			assertThat(elegidas.stream().filter(p -> p != 1 && p != 4)).hasSize(2).allMatch(p -> Set.of(2, 3, 5, 6).contains(p));
			distintos.add(elegidas);
		}
		// Con 200 sorteos salen las seis combinaciones posibles de 2 de 4.
		assertThat(distintos).hasSize(6);
	}

	@Test
	void la_misma_semilla_da_el_mismo_sorteo_y_mezclar_cambia_el_orden() {
		List<Candidate> entradas = List.of(new Candidate(1, null), new Candidate(2, null), new Candidate(3, null),
				new Candidate(4, null), new Candidate(5, null));
		assertThat(Draw.questions(entradas, Map.of(), true, semilla(3)))
				.isEqualTo(Draw.questions(entradas, Map.of(), true, semilla(3)));
		assertThat(Draw.questions(entradas, Map.of(), false, semilla(3))).containsExactly(1, 2, 3, 4, 5);
		Set<List<Integer>> ordenes = new HashSet<>();
		RandomGenerator random = semilla(11);
		for (int i = 0; i < 50; i++) {
			ordenes.add(Draw.questions(entradas, Map.of(), true, random));
		}
		assertThat(ordenes.size()).isGreaterThan(1);
	}
}
