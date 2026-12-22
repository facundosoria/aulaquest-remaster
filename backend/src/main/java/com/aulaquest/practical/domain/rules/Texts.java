package com.aulaquest.practical.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/** Lo que comparten las reglas de los textos que entran a {@code practical}. */
final class Texts {

	private Texts() {
	}

	static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}

	/** Caracteres como los cuenta {@code varchar(n)} en PostgreSQL: puntos de código (una sílaba hangul es uno). */
	static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	/** Sin mitades sueltas de un par sustituto: al pasar a UTF-8 se cambiarían por {@code ?} y no se guardaría lo mismo. */
	static boolean isWellFormed(String text) {
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (Character.isHighSurrogate(c)) {
				if (i + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(i + 1))) {
					return false;
				}
				i++;
			} else if (Character.isLowSurrogate(c)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Los bytes de un texto bien formado en UTF-8, sin armar el arreglo: un archivo de 1 MiB se mide sin copiarlo.
	 * Deja de contar al pasar {@code stopAfter} y devuelve lo contado hasta ahí (más que {@code stopAfter}).
	 */
	static long utf8Bytes(String text, long stopAfter) {
		long bytes = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c < 0x80) {
				bytes += 1;
			} else if (c < 0x800) {
				bytes += 2;
			} else if (Character.isHighSurrogate(c)) {
				// Un par sustituto es un punto de código de cuatro bytes; el texto ya se sabe bien formado.
				bytes += 4;
				i++;
			} else {
				bytes += 3;
			}
			if (bytes > stopAfter) {
				return bytes;
			}
		}
		return bytes;
	}

	/** Solo letras y dígitos ASCII y los caracteres de {@code others}. */
	static boolean onlyAscii(String text, String others) {
		for (int i = 0; i < text.length(); i++) {
			if (!isAsciiLetterOrDigit(text.charAt(i)) && others.indexOf(text.charAt(i)) < 0) {
				return false;
			}
		}
		return true;
	}

	static boolean isAsciiLetterOrDigit(char c) {
		return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
	}

	/**
	 * Texto de una línea que se ve entero: cada punto de código es una letra, una marca, un dígito, un signo, un
	 * símbolo o el espacio común. Quedan afuera, por no estar en la lista, los de control, los de formato (U+200B,
	 * U+202E), los otros espacios, los saltos de línea, el uso privado, los sustitutos sueltos y lo no asignado.
	 */
	static boolean isVisibleLine(String text) {
		return text.codePoints().allMatch(Texts::isVisible);
	}

	private static boolean isVisible(int codePoint) {
		if (codePoint == ' ') {
			return true;
		}
		return switch (Character.getType(codePoint)) {
			case Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
					Character.MODIFIER_LETTER, Character.OTHER_LETTER, Character.NON_SPACING_MARK,
					Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK, Character.DECIMAL_DIGIT_NUMBER,
					Character.LETTER_NUMBER, Character.OTHER_NUMBER, Character.DASH_PUNCTUATION,
					Character.START_PUNCTUATION, Character.END_PUNCTUATION, Character.CONNECTOR_PUNCTUATION,
					Character.OTHER_PUNCTUATION, Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL,
					Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL, Character.INITIAL_QUOTE_PUNCTUATION,
					Character.FINAL_QUOTE_PUNCTUATION -> true;
			default -> false;
		};
	}
}
