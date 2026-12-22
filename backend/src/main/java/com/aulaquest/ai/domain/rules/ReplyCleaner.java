package com.aulaquest.ai.domain.rules;

import java.util.Objects;
import java.util.Optional;

/**
 * La respuesta del modelo es contenido no confiable. Se copia solo lo de la lista permitida, por categoría
 * Unicode: letras, marcas, números, puntuación, símbolos, espacios, salto de línea y tabulación. Todo lo demás
 * queda afuera: controles, formato (también los que invierten la dirección del texto y los de ancho cero),
 * separadores de línea y de párrafo, uso privado, sin asignar y sustitutos sueltos. De las letras y marcas
 * permitidas se sacan además las que no se ven (rellenos de hangul, el unidor de grafemas y los selectores de
 * variación suplementarios). Se corta en 8.000 caracteres (code points). Lo que queda sin una letra, número,
 * signo ni símbolo es una respuesta vacía.
 *
 * <p>El resultado es texto, no HTML: quien lo muestra no lo interpreta.
 */
public final class ReplyCleaner {

	public static final int MAX_LENGTH = 8_000;

	/** @param truncated si se cortó en {@link #MAX_LENGTH} */
	public record Cleaned(String text, boolean truncated) {
	}

	private ReplyCleaner() {
	}

	/** @return vacío si no queda nada que leer: cuenta como falla del proveedor */
	public static Optional<Cleaned> clean(String raw) {
		Objects.requireNonNull(raw, "Falta la respuesta");
		StringBuilder kept = new StringBuilder();
		int count = 0;
		boolean visible = false;
		boolean truncated = false;
		int length;
		for (int at = 0; at < raw.length(); at += length) {
			int code = raw.codePointAt(at);
			length = Character.charCount(code);
			if (!isAllowed(code)) {
				continue;
			}
			if (count == MAX_LENGTH) {
				truncated = true;
				break;
			}
			kept.appendCodePoint(code);
			count++;
			visible |= isVisible(code);
		}
		return visible ? Optional.of(new Cleaned(kept.toString(), truncated)) : Optional.empty();
	}

	/** Si tiene algo que leer: la misma regla que decide que una respuesta está vacía. */
	public static boolean hasSomethingToRead(String text) {
		return clean(text).isPresent();
	}

	/**
	 * El texto en una sola línea, con la misma lista de lo permitido: cada tramo de espacios, saltos de línea o
	 * controles queda como un espacio; lo demás que no está permitido se descarta.
	 */
	static String oneLine(String text) {
		StringBuilder line = new StringBuilder();
		boolean gap = false;
		for (int code : text.codePoints().toArray()) {
			if (Character.isISOControl(code) || Character.isSpaceChar(code)) {
				gap = !line.isEmpty();
			} else if (isAllowed(code)) {
				if (gap) {
					line.append(' ');
					gap = false;
				}
				line.appendCodePoint(code);
			}
		}
		return line.toString();
	}

	private static boolean isAllowed(int code) {
		if (code == '\n' || code == '\t') {
			return true;
		}
		if (code == 0x034F || code == 0x115F || code == 0x1160 || code == 0x3164 || code == 0xFFA0
				|| (code >= 0xE0100 && code <= 0xE01EF)) {
			return false;
		}
		return isVisible(code) || switch (Character.getType(code)) {
			case Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK,
					Character.SPACE_SEPARATOR -> true;
			default -> false;
		};
	}

	private static boolean isVisible(int code) {
		return switch (Character.getType(code)) {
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
}
