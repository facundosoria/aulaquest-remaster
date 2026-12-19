package com.aulaquest.theoretical.domain.rules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * El sorteo de un intento, con el azar que le den (los tests fijan la semilla): de cada grupo, N preguntas
 * distintas; las fijas, siempre; el orden de la composición o mezclado. En emparejar se mezcla la
 * derecha y en ordenar los elementos ({@code th/services/impl/VisiblePayload.java:90-93}); en ordenar,
 * <b>nunca</b> el orden correcto: si la mezcla sale igual, se mezcla otra vez ({@code PLAN.md} §11 n.º 158).
 */
public final class Draw {

	private Draw() {
	}

	/** Una entrada de la composición: su posición y su grupo ({@code null} si va siempre). */
	public record Candidate(int position, String pool) {
	}

	/** Las posiciones de la composición que recibe el intento, en el orden en que las va a ver. */
	public static List<Integer> questions(List<Candidate> entries, Map<String, Integer> drawCounts, boolean shuffle,
			RandomGenerator random) {
		List<Candidate> ordered = entries.stream().sorted(Comparator.comparingInt(Candidate::position)).toList();
		Map<String, List<Candidate>> pools = new LinkedHashMap<>();
		List<Candidate> chosen = new ArrayList<>();
		for (Candidate entry : ordered) {
			if (entry.pool() == null) {
				chosen.add(entry);
			} else {
				pools.computeIfAbsent(entry.pool(), key -> new ArrayList<>()).add(entry);
			}
		}
		for (Map.Entry<String, List<Candidate>> pool : pools.entrySet()) {
			List<Candidate> members = shuffled(pool.getValue(), random);
			chosen.addAll(members.subList(0, Math.min(drawCounts.getOrDefault(pool.getKey(), 0), members.size())));
		}
		List<Integer> positions = new ArrayList<>(chosen.stream().map(Candidate::position).sorted().toList());
		return shuffle ? shuffled(positions, random) : positions;
	}

	/** Una mezcla uniforme (Fisher–Yates). */
	public static <T> List<T> shuffled(List<T> values, RandomGenerator random) {
		List<T> copy = new ArrayList<>(values);
		for (int i = copy.size() - 1; i > 0; i--) {
			int j = random.nextInt(i + 1);
			T swap = copy.get(i);
			copy.set(i, copy.get(j));
			copy.set(j, swap);
		}
		return copy;
	}

	/** Una mezcla distinta del orden correcto (con dos elementos o más, siempre hay una). */
	public static List<String> neverCorrect(List<String> correct, RandomGenerator random) {
		if (correct.size() < 2) {
			return List.copyOf(correct);
		}
		List<String> mixed = shuffled(correct, random);
		while (mixed.equals(correct)) {
			mixed = shuffled(correct, random);
		}
		return mixed;
	}
}
