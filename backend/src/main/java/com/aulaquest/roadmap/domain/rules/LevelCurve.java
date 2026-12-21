package com.aulaquest.roadmap.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * La curva de niveles ({@code PAR-09}): la XP que pide cada nivel. El nivel de un alumno es el último cuya XP pedida es
 * menor o igual a su XP total, como el viejo
 * ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/services/LevelService.java:67-91}).
 *
 * <p>El valor llega de {@code administration.spi.Parameters} como objeto {@code {level_1: 0, level_2: 250, …}}. El
 * número de nivel se lee de la clave y no de su orden: en {@code jsonb} las claves no conservan orden y
 * {@code level_10} quedaría antes de {@code level_2} (como el viejo, {@code clients/backoffice/ParLevelCurve.java:10-16}).
 * {@code administration} ya revisó al guardarla que los niveles vayan 1, 2, 3… sin saltos, que el primero sea 0 y que
 * la XP crezca ({@code administration/domain/rules/ParameterRules.java}); si aun así llega rota, es un error de
 * programación ({@link IllegalStateException}), no del alumno.
 */
public final class LevelCurve {

	private static final Pattern LEVEL_KEY = Pattern.compile("level_([1-9][0-9]{0,3})");

	private final List<Long> xpByLevel;

	private LevelCurve(List<Long> xpByLevel) {
		this.xpByLevel = List.copyOf(xpByLevel);
	}

	/** El nivel de un alumno con su XP total. {@code nextLevelXp} y {@code xpToNextLevel} son {@code null} en el último. */
	public record Level(int level, long xpRequired, Long nextLevelXp, Long xpToNextLevel, boolean maxLevel) {
	}

	/** Lee el valor de {@code PAR-09}. */
	public static LevelCurve of(Map<?, ?> value) {
		if (value == null || value.isEmpty()) {
			throw new IllegalStateException("PAR-09 viene vacío");
		}
		TreeMap<Integer, Long> levels = new TreeMap<>();
		for (Map.Entry<?, ?> entry : value.entrySet()) {
			Matcher key = LEVEL_KEY.matcher(String.valueOf(entry.getKey()));
			if (!key.matches() || !(entry.getValue() instanceof Number xp)) {
				throw new IllegalStateException("PAR-09 tiene una entrada que no es level_N con un número: " + entry.getKey());
			}
			levels.put(Integer.parseInt(key.group(1)), xp.longValue());
		}
		List<Long> ordered = new ArrayList<>();
		int expected = 1;
		for (Map.Entry<Integer, Long> level : levels.entrySet()) {
			if (level.getKey() != expected++) {
				throw new IllegalStateException("PAR-09 salta del nivel " + (expected - 2) + " al " + level.getKey());
			}
			if (!ordered.isEmpty() && level.getValue() <= ordered.getLast()) {
				throw new IllegalStateException("PAR-09 no crece en el nivel " + level.getKey());
			}
			ordered.add(level.getValue());
		}
		if (ordered.getFirst() != 0) {
			throw new IllegalStateException("PAR-09 no empieza en 0");
		}
		return new LevelCurve(ordered);
	}

	/** El nivel de una XP total (que nunca es negativa). */
	public Level levelFor(long totalXp) {
		int index = 0;
		for (int i = 0; i < xpByLevel.size(); i++) {
			if (xpByLevel.get(i) <= totalXp) {
				index = i;
			} else {
				break;
			}
		}
		boolean last = index == xpByLevel.size() - 1;
		Long next = last ? null : xpByLevel.get(index + 1);
		return new Level(index + 1, xpByLevel.get(index), next, last ? null : next - totalXp, last);
	}
}
