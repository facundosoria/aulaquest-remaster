package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/**
 * Respuesta corta, como el viejo ({@code th/grading/impl/ShortAnswerCorrector.java:120-171}): sin tildes, sin
 * mayúsculas y sin espacios en los extremos; con tolerancia a errores, una distancia de edición de 0 hasta 4
 * letras, 1 de 5 a 8 y 2 desde 9 (medida sobre la aceptada). Todo o nada, sin penalidad.
 */
public final class ShortAnswerCorrector implements Corrector {

	private static final Pattern DIACRITICS = Pattern.compile("\\p{M}");
	private static final int SHORT_WORD = 4;
	private static final int MEDIUM_WORD = 8;

	@Override
	public QuestionType type() {
		return QuestionType.SHORT_ANSWER;
	}

	@Override
	public BigDecimal score(JsonNode key, JsonNode answer) {
		if (answer == null || !answer.isObject() || key == null) {
			return BigDecimal.ZERO;
		}
		JsonNode text = answer.path("text");
		if (!text.isString()) {
			return BigDecimal.ZERO;
		}
		String given = normalize(text.stringValue());
		if (given.isEmpty()) {
			return BigDecimal.ZERO;
		}
		boolean tolerant = key.path("typoTolerance").booleanValue(false);
		for (JsonNode accepted : key.path("accepted")) {
			if (accepted.isString() && matches(given, normalize(accepted.stringValue()), tolerant)) {
				return BigDecimal.ONE;
			}
		}
		return BigDecimal.ZERO;
	}

	private static boolean matches(String given, String target, boolean tolerant) {
		if (target.isEmpty()) {
			return false;
		}
		return given.equals(target) || (tolerant && close(given, target));
	}

	private static boolean close(String given, String target) {
		int allowed = target.length() <= SHORT_WORD ? 0 : target.length() <= MEDIUM_WORD ? 1 : 2;
		if (allowed == 0 || Math.abs(given.length() - target.length()) > allowed) {
			return false;
		}
		return distance(given, target) <= allowed;
	}

	/** Levenshtein con dos filas. */
	private static int distance(String a, String b) {
		int[] previous = new int[b.length() + 1];
		int[] current = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) {
			previous[j] = j;
		}
		for (int i = 1; i <= a.length(); i++) {
			current[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
			}
			int[] swap = previous;
			previous = current;
			current = swap;
		}
		return previous[b.length()];
	}

	static String normalize(String text) {
		String plain = DIACRITICS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
		return plain.trim().toLowerCase(Locale.ROOT);
	}
}
