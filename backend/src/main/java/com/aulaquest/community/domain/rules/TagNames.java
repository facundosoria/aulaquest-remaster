package com.aulaquest.community.domain.rules;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Las etiquetas de una publicación. Una etiqueta se guarda <b>normalizada</b>: sin tildes, en minúsculas, con
 * espacios y {@code _} como {@code -}, como el viejo ({@code services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/forums/domain/TagNormalizer.java:28-39};
 * el viejo no cambiaba el {@code _}). El largo se revisa <b>después</b> de normalizar: hasta 50 caracteres
 * (puntos de código, como cuenta {@code varchar(50)}), y la clave se arma con NFD, sin marcas, <b>NFC de
 * nuevo</b> y minúsculas con {@code Locale.ROOT}: una sílaba hangul sin recomponer son tres letras
 * ({@code entrada-sin-limite}, {@code docs/fallos.md}), y una {@code İ} pierde su punto con la marca y queda
 * {@code i}.
 *
 * <p>Una etiqueta repetida en la misma publicación cuenta una vez (el viejo contaba las cinco antes de
 * quitar repetidas: {@code CreateQuestionRequest.java:41-42}). Para que el pedido no obligue a normalizar una
 * lista sin fin, la lista cruda tiene hasta {@link #MAX_RAW} etiquetas y cada una hasta {@link #MAX_RAW_LENGTH}
 * caracteres antes de normalizar (más largas solo pueden ser de marcas o de espacios).
 */
public final class TagNames {

	public static final int MAX_TAGS = 5;
	public static final int MAX_LENGTH = 50;
	/** La lista que entra, antes de quitar repetidas. */
	public static final int MAX_RAW = 20;
	/** Una etiqueta que entra, antes de normalizarla. */
	public static final int MAX_RAW_LENGTH = 200;

	private TagNames() {
	}

	/**
	 * Las claves de la lista, sin repetir y en el orden en que vinieron. {@code null} es sin etiquetas.
	 *
	 * @throws ProblemException {@code validation-error} si hay más de 5 distintas, alguna queda vacía o pasa de
	 *     50 después de normalizar, o la lista pasa de {@link #MAX_RAW}
	 */
	public static List<String> keys(List<String> raw) {
		if (raw == null || raw.isEmpty()) {
			return List.of();
		}
		if (raw.size() > MAX_RAW) {
			throw invalid("Hay como mucho " + MAX_TAGS + " etiquetas.");
		}
		Set<String> keys = new LinkedHashSet<>();
		for (String tag : raw) {
			keys.add(key(tag));
		}
		if (keys.size() > MAX_TAGS) {
			throw invalid("Hay como mucho " + MAX_TAGS + " etiquetas.");
		}
		return new ArrayList<>(keys);
	}

	/** La etiqueta normalizada, de 1 a 50 caracteres. */
	public static String key(String raw) {
		if (raw == null) {
			throw invalid("Una etiqueta está vacía.");
		}
		if (length(raw) > MAX_RAW_LENGTH) {
			throw invalid("Una etiqueta tiene como mucho " + MAX_LENGTH + " caracteres.");
		}
		if (raw.indexOf('\0') >= 0) {
			throw invalid("Una etiqueta tiene un carácter que no se acepta.");
		}
		String key = normalize(raw);
		if (key.isEmpty()) {
			throw invalid("Una etiqueta está vacía.");
		}
		if (length(key) > MAX_LENGTH) {
			throw invalid("Una etiqueta tiene como mucho " + MAX_LENGTH + " caracteres.");
		}
		return key;
	}

	/** NFD, sin marcas, NFC, minúsculas; los espacios y el {@code _} son {@code -} y no quedan en los bordes. */
	static String normalize(String raw) {
		String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
		StringBuilder unmarked = new StringBuilder(decomposed.length());
		decomposed.codePoints().filter(cp -> !isMark(cp)).forEach(unmarked::appendCodePoint);
		String composed = Normalizer.normalize(unmarked, Normalizer.Form.NFC);
		StringBuilder out = new StringBuilder(composed.length());
		boolean gap = false;
		for (int i = 0; i < composed.length();) {
			int cp = composed.codePointAt(i);
			i += Character.charCount(cp);
			if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
				gap = out.length() > 0;
				continue;
			}
			if (gap) {
				out.append('-');
				gap = false;
			}
			out.appendCodePoint(cp == '_' ? '-' : cp);
		}
		return out.toString().toLowerCase(Locale.ROOT);
	}

	private static boolean isMark(int cp) {
		int type = Character.getType(cp);
		return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
				|| type == Character.ENCLOSING_MARK;
	}

	private static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
