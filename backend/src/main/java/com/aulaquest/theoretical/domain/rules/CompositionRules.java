package com.aulaquest.theoretical.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Las reglas de una composición, del viejo: cada entrada vale más de 0 y hasta 100 con dos decimales; una
 * pregunta no se repite; un grupo sortea N de las suyas, que valen todas lo mismo, y tiene más que N
 * ({@code th/services/impl/QuestionPoolRules.java:92-101}); lo que recibe cada intento suma 100 con un
 * desvío de 0,005 por pregunta hasta 0,05 ({@code th/services/impl/FullScoreRule.java:33}, {@code :48},
 * {@code :51}). Nuevos: hasta 100 entradas y 20 grupos ({@code PLAN.md} §11 n.º 154).
 */
public final class CompositionRules {

	public static final int MAX_ENTRIES = 100;
	public static final int MAX_POOLS = 20;
	public static final Pattern KEY = Pattern.compile("[a-z0-9_-]{1,40}");

	private static final BigDecimal HUNDRED = new BigDecimal("100.00");
	private static final BigDecimal PER_QUESTION = new BigDecimal("0.005");
	private static final BigDecimal MAX_DEVIATION = new BigDecimal("0.05");

	private CompositionRules() {
	}

	/** @param pool la clave del grupo, o {@code null} si la pregunta va siempre */
	public record Entry(UUID questionId, BigDecimal points, String pool) {
	}

	public record Pool(String key, int drawCount) {
	}

	/** Revisa la composición entera; lanza {@code VALIDATION_ERROR} con lo primero que no cumple. */
	public static void check(List<Entry> entries, List<Pool> pools) {
		if (entries == null || entries.isEmpty() || entries.size() > MAX_ENTRIES) {
			throw invalid("Una composición tiene de 1 a " + MAX_ENTRIES + " preguntas.");
		}
		List<Pool> declared = pools == null ? List.of() : pools;
		if (declared.size() > MAX_POOLS) {
			throw invalid("Una composición tiene hasta " + MAX_POOLS + " grupos.");
		}
		Map<String, Integer> drawCounts = new HashMap<>();
		for (Pool pool : declared) {
			if (pool.key() == null || !KEY.matcher(pool.key()).matches()) {
				throw invalid("La clave de un grupo es de 1 a 40 caracteres de a-z, 0-9, - y _.");
			}
			if (pool.drawCount() < 1) {
				throw invalid("Un grupo sortea al menos una pregunta.");
			}
			if (drawCounts.put(pool.key(), pool.drawCount()) != null) {
				throw invalid("Hay dos grupos con la clave " + pool.key() + ".");
			}
		}
		Set<UUID> questions = new HashSet<>();
		Map<String, List<BigDecimal>> members = new HashMap<>();
		List<BigDecimal> received = new ArrayList<>();
		for (Entry entry : entries) {
			if (entry.questionId() == null) {
				throw invalid("Falta la pregunta de una entrada.");
			}
			if (!questions.add(entry.questionId())) {
				throw invalid("Una pregunta no se repite en la composición.");
			}
			points(entry.points());
			if (entry.pool() == null) {
				received.add(entry.points());
			} else if (!drawCounts.containsKey(entry.pool())) {
				throw invalid("Una entrada nombra un grupo que no existe: " + entry.pool() + ".");
			} else {
				members.computeIfAbsent(entry.pool(), key -> new ArrayList<>()).add(entry.points());
			}
		}
		for (Pool pool : declared) {
			List<BigDecimal> mine = members.getOrDefault(pool.key(), List.of());
			if (mine.size() <= pool.drawCount()) {
				throw invalid("El grupo " + pool.key() + " necesita más preguntas que las " + pool.drawCount()
						+ " que sortea.");
			}
			BigDecimal each = mine.getFirst();
			if (mine.stream().anyMatch(points -> points.compareTo(each) != 0)) {
				throw invalid("Las preguntas del grupo " + pool.key() + " valen todas lo mismo.");
			}
			for (int i = 0; i < pool.drawCount(); i++) {
				received.add(each);
			}
		}
		BigDecimal total = received.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
		if (total.subtract(HUNDRED).abs().compareTo(tolerance(received.size())) > 0) {
			throw invalid("Lo que recibe cada intento suma 100; suma " + total.toPlainString() + ".");
		}
	}

	/** El desvío admitido: 0,005 por pregunta del intento, hasta 0,05. */
	public static BigDecimal tolerance(int questions) {
		return PER_QUESTION.multiply(BigDecimal.valueOf(questions)).min(MAX_DEVIATION);
	}

	private static void points(BigDecimal points) {
		if (points == null || points.signum() <= 0 || points.compareTo(HUNDRED) > 0
				|| points.stripTrailingZeros().scale() > 2) {
			throw invalid("Cada pregunta vale más de 0 y hasta 100 puntos, con dos decimales.");
		}
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
