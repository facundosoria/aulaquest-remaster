package com.aulaquest.courses.domain.rules;

import java.text.Normalizer;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * El único punto que revisa los textos del material: los normaliza (NFC, saltos de línea {@code \n}, tabuladores como
 * espacios, sin espacios en las puntas) y los acepta por la lista de lo permitido: letras, marcas, números,
 * puntuación, símbolos, el espacio, el unificador de emojis y, en una descripción, el salto de línea. Quedan afuera
 * los de control, los que invierten la dirección o no se ven, y los demás. El largo se cuenta después de normalizar y
 * en puntos de código, como {@code varchar} de PostgreSQL.
 */
public final class ContentText {

	public static final int MAX_TITLE = 200;
	public static final int MAX_DESCRIPTION = 2_000;

	/** Antes de normalizar no se mira nada más largo que esto por cada carácter permitido. */
	private static final int RAW_FACTOR = 8;
	private static final int ZERO_WIDTH_JOINER = 0x200D;

	private ContentText() {
	}

	/** Obligatorio y de una sola línea. */
	public static String title(String raw) {
		String clean = clean(raw, MAX_TITLE, false, "El título");
		if (clean == null) {
			throw invalid("El título es obligatorio.");
		}
		return clean;
	}

	/** {@code null} si no trae nada. */
	public static String description(String raw) {
		return clean(raw, MAX_DESCRIPTION, true, "La descripción");
	}

	private static String clean(String raw, int max, boolean lines, String what) {
		if (raw == null) {
			return null;
		}
		if (raw.length() > max * RAW_FACTOR) {
			throw tooLong(what, max);
		}
		String text = Normalizer.normalize(raw, Normalizer.Form.NFC)
				.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ').strip();
		if (text.codePointCount(0, text.length()) > max) {
			throw tooLong(what, max);
		}
		if (!text.codePoints().allMatch(point -> point == ' ' || point == ZERO_WIDTH_JOINER
				|| lines && point == '\n' || isVisible(point))) {
			throw invalid(what + " tiene un carácter que no se acepta.");
		}
		// Solo marcas o unificadores no dicen nada: es lo mismo que vacío.
		return text.codePoints().anyMatch(point -> isVisible(point) && !isMark(point)) ? text : null;
	}

	private static boolean isVisible(int point) {
		return isMark(point) || switch (Character.getType(point)) {
			case Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
					Character.MODIFIER_LETTER, Character.OTHER_LETTER, Character.DECIMAL_DIGIT_NUMBER,
					Character.LETTER_NUMBER, Character.OTHER_NUMBER, Character.CONNECTOR_PUNCTUATION,
					Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
					Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
					Character.OTHER_PUNCTUATION, Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL,
					Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL -> true;
			default -> false;
		};
	}

	private static boolean isMark(int point) {
		int type = Character.getType(point);
		return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
				|| type == Character.COMBINING_SPACING_MARK;
	}

	private static ProblemException tooLong(String what, int max) {
		return invalid(what + " admite hasta " + max + " caracteres.");
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
