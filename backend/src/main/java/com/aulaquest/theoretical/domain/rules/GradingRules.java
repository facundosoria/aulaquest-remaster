package com.aulaquest.theoretical.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Lo que trae un guardado del docente ({@code theoretical-correccion}, "Corregir"): para <b>cada</b> abierta con texto
 * del intento y para ninguna otra pregunta, los puntos (de 0 a lo que vale, con hasta dos decimales,
 * {@code th/dtos/corrections/SettleCorrectionRequest.java:32-33}) y una devolución optativa de hasta 2.000 caracteres
 * ({@code :47-50}). Si algo no entra, 400 y no se guarda nada.
 */
public final class GradingRules {

	/** Uno por pregunta: con menos habría intentos que nadie puede corregir. */
	public static final int MAX_SCORES = CompositionRules.MAX_ENTRIES;
	public static final int MAX_FEEDBACK = 2_000;

	private GradingRules() {
	}

	/** Como llega: la posición es un número para que 1,5 sea 400 y no 1. */
	public record Score(BigDecimal position, BigDecimal points, String feedback) {
	}

	/** Revisado: puntos con dos decimales y la devolución recortada, o {@code null} si no hay. */
	public record Mark(BigDecimal points, String feedback) {

		/** El mismo guardado: puntos iguales como números y la misma devolución. */
		public boolean sameAs(BigDecimal savedPoints, String savedFeedback) {
			return savedPoints != null && points.compareTo(savedPoints) == 0 && Objects.equals(feedback, savedFeedback);
		}
	}

	/** @param open lo que vale cada abierta con texto, por posición */
	public static Map<Integer, Mark> check(List<Score> scores, Map<Integer, BigDecimal> open) {
		if (scores == null || scores.isEmpty() || scores.size() > MAX_SCORES) {
			throw invalid("Una corrección trae de 1 a " + MAX_SCORES + " puntajes.");
		}
		Map<Integer, Mark> marks = new TreeMap<>();
		for (Score score : scores) {
			if (score == null || score.position() == null || score.points() == null) {
				throw invalid("Cada puntaje trae position y points.");
			}
			Integer position = open.keySet().stream()
					.filter(p -> score.position().compareTo(BigDecimal.valueOf(p)) == 0).findFirst()
					.orElseThrow(() -> invalid("Solo se puntúan las abiertas respondidas; no la posición "
							+ score.position() + "."));
			BigDecimal points = score.points();
			if (points.signum() < 0 || points.compareTo(open.get(position)) > 0 || points.stripTrailingZeros().scale() > 2) {
				throw invalid("Los puntos de la " + position + " van de 0 a " + open.get(position).toPlainString()
						+ ", con hasta dos decimales.");
			}
			String feedback = score.feedback() == null ? "" : score.feedback().strip();
			if (feedback.codePointCount(0, feedback.length()) > MAX_FEEDBACK) {
				throw invalid("La devolución tiene como mucho " + MAX_FEEDBACK + " caracteres.");
			}
			QuestionShapes.requireWellFormed(feedback, "La devolución");
			if (marks.put(position, new Mark(points.setScale(2, RoundingMode.UNNECESSARY),
					feedback.isEmpty() ? null : feedback)) != null) {
				throw invalid("La posición " + position + " está dos veces.");
			}
		}
		if (marks.size() != open.size()) {
			throw invalid("Falta puntuar alguna abierta respondida.");
		}
		return marks;
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
