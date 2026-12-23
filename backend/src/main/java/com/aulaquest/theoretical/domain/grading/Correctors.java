package com.aulaquest.theoretical.domain.grading;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.aulaquest.theoretical.domain.rules.QuestionType;

/**
 * Un corrector por tipo. Si a un tipo le falta el suyo, la clase no carga y la aplicación no arranca, como
 * el viejo ({@code th/services/GradingService.java:130-134}).
 */
public final class Correctors {

	private static final Map<QuestionType, Corrector> BY_TYPE = byType(List.of(new MultipleChoiceCorrector(),
			new TrueFalseCorrector(), new ShortAnswerCorrector(), new NumericCorrector(), new MatchingCorrector(),
			new OrderingCorrector(), new OpenAnswerCorrector()));

	private Correctors() {
	}

	public static Corrector of(QuestionType type) {
		return BY_TYPE.get(type);
	}

	static Map<QuestionType, Corrector> byType(List<Corrector> correctors) {
		Map<QuestionType, Corrector> map = new EnumMap<>(QuestionType.class);
		for (Corrector corrector : correctors) {
			if (map.put(corrector.type(), corrector) != null) {
				throw new IllegalStateException("Dos correctores para " + corrector.type());
			}
		}
		for (QuestionType type : QuestionType.values()) {
			if (!map.containsKey(type)) {
				throw new IllegalStateException("Falta el corrector de " + type);
			}
		}
		return Map.copyOf(map);
	}
}
