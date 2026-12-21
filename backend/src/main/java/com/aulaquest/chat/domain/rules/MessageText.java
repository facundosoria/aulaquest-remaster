package com.aulaquest.chat.domain.rules;

import java.text.Normalizer;
import java.util.Locale;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * El único punto que revisa el texto de un mensaje ({@code AGENTS.md}, "Cómo se trabaja" n.º 7): lo normaliza y lo
 * acepta por la <b>lista de lo permitido</b>, nunca buscando lo prohibido. Es también la regla del motivo, el
 * comentario y las notas ({@link #otherText}, que usa {@link ChatLimits}): todo texto libre del chat pasa por acá. El mensaje es texto plano y nunca se
 * interpreta (ni como HTML ni como Markdown), así que {@code <script>} o {@code data:text/html,…} son texto.
 *
 * <p>Normalizar: pasa a NFC y cambia {@code \r\n} y {@code \r} por {@code \n}. No recorta nada: el texto vuelve como
 * lo escribió quien lo mandó, ya normalizado. El largo (de 1 a {@value #MAX_LENGTH}) se cuenta <b>después</b> de
 * normalizar y en caracteres (puntos de código, como {@code char_length} de PostgreSQL: un emoji o una sílaba hangul
 * es uno), que es lo que se guarda. NFC puede alargar un texto: {@code U+0958} (devanagari QA) pasa a dos caracteres.
 *
 * <p>Se acepta, por categoría Unicode del carácter ya normalizado: letras, marcas, números, puntuación y símbolos
 * (los emojis son símbolos), el espacio {@code U+0020}, el salto de línea {@code \n} y el unificador de emojis
 * {@code U+200D}. Se rechaza todo lo demás: caracteres de control (también el tabulador y {@code U+0085}), de formato
 * (los que invierten la dirección o no se ven: {@code U+202E}, {@code U+2066}, {@code U+200B}, las etiquetas de
 * {@code U+E0000}), los separadores de línea y de párrafo, los otros espacios ({@code U+00A0}, {@code U+3000}), de
 * uso privado, sin asignar y sustitutos sueltos.
 *
 * <p>Dos precisiones sobre la lista, para que no queden mensajes que no dicen nada: el {@code U+200D} solo vale
 * <em>entre</em> dos caracteres que no son espacio, salto de línea ni otro {@code U+200D} (une un emoji con otro,
 * o una consonante con su virama; solo, al borde o junto a un espacio, no une nada y es un carácter que no se ve),
 * y el mensaje tiene que tener al menos una letra, un número, un signo de puntuación o un símbolo (solo marcas o
 * solo espacios es vacío). Un carácter que se ve en blanco pero es una letra o un símbolo ({@code U+3164},
 * {@code U+2800}) pasa: la categoría no lo distingue, y es lo que se acepta a cambio de no mantener una lista de
 * lo prohibido.
 *
 * <p>Del viejo: el tope de 2.000 ({@code services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/chat/message/TextOnlyFilter.java:22},
 * {@code .../db/migration/V20__create_chat_core_schema.sql:106}). El viejo aceptaba una lista cerrada de emojis y
 * rechazaba {@code data:} y el base64 con expresiones regulares ({@code TextOnlyFilter.java:50-54}); acá no.
 */
public final class MessageText {

	public static final int MAX_LENGTH = 2_000;

	private static final int ZERO_WIDTH_JOINER = 0x200D;

	private MessageText() {
	}

	/**
	 * El texto normalizado y revisado, listo para guardar.
	 *
	 * @throws ProblemException 400 si es nulo, vacío, de más de {@value #MAX_LENGTH} caracteres o tiene uno fuera de
	 *         la lista
	 */
	public static String of(String raw) {
		if (raw == null) {
			throw invalid("Hay que escribir un mensaje.");
		}
		return checked(normalized(raw), MAX_LENGTH, "El mensaje tiene como mucho " + MAX_LENGTH + " caracteres.",
				"El mensaje tiene un carácter que no se acepta.", "Hay que escribir un mensaje.");
	}

	/**
	 * La misma regla para los otros textos libres del chat (el motivo de ocultar, el comentario de un reporte y las
	 * notas: {@link ChatLimits}), para que nada de lo que se guarda pase por otro filtro: normaliza igual, recorta los
	 * espacios de las puntas, cuenta después de recortar y acepta la misma lista. {@code what} va con mayúscula
	 * ("El motivo").
	 *
	 * @throws ProblemException 400 si queda vacío, pasa de {@code max} caracteres o tiene uno fuera de la lista
	 */
	static String otherText(String raw, String what, int max) {
		String text = normalized(raw).strip();
		return checked(text, max, what + " tiene como mucho " + max + " caracteres.",
				what + " tiene un carácter que no se acepta.", "Hay que escribir " + what.toLowerCase(Locale.ROOT) + ".");
	}

	private static String normalized(String raw) {
		return Normalizer.normalize(raw, Normalizer.Form.NFC).replace("\r\n", "\n").replace('\r', '\n');
	}

	private static String checked(String text, int max, String tooLong, String notAllowed, String empty) {
		int length = text.codePointCount(0, text.length());
		if (length > max) {
			throw invalid(tooLong);
		}
		int[] points = text.codePoints().toArray();
		boolean written = false;
		for (int i = 0; i < points.length; i++) {
			int point = points[i];
			if (point == ZERO_WIDTH_JOINER) {
				if (!joins(points, i)) {
					throw invalid(notAllowed);
				}
			}
			else if (!isAllowed(point)) {
				throw invalid(notAllowed);
			}
			written = written || isWritten(point);
		}
		if (!written) {
			throw invalid(empty);
		}
		return text;
	}

	/** Si el carácter está en la lista (sin el unificador, que depende de sus vecinos). */
	static boolean isAllowed(int point) {
		if (point == ' ' || point == '\n') {
			return true;
		}
		return switch (Character.getType(point)) {
			case Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
					Character.MODIFIER_LETTER, Character.OTHER_LETTER,
					Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK,
					Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER,
					Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
					Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION,
					Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION,
					Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL, Character.MODIFIER_SYMBOL,
					Character.OTHER_SYMBOL -> true;
			default -> false;
		};
	}

	/** Si cuenta como "algo escrito": letra, número, puntuación o símbolo (no marca, no espacio). */
	private static boolean isWritten(int point) {
		return point != ZERO_WIDTH_JOINER && isAllowed(point) && !isMark(point) && point != ' ' && point != '\n';
	}

	private static boolean isMark(int point) {
		int type = Character.getType(point);
		return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
				|| type == Character.COMBINING_SPACING_MARK;
	}

	/** El unificador une si tiene algo a cada lado que no es espacio, salto de línea ni otro unificador. */
	private static boolean joins(int[] points, int index) {
		return index > 0 && index < points.length - 1 && isJoinable(points[index - 1])
				&& isJoinable(points[index + 1]);
	}

	private static boolean isJoinable(int point) {
		return point != ' ' && point != '\n' && point != ZERO_WIDTH_JOINER;
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
