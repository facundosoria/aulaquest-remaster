package com.aulaquest.courses.domain.rules;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * La clave con la que se comparan los nombres para que no se repitan: sin tildes, en minúsculas, y
 * con espacios, {@code _} y {@code -} como un mismo separador. "Inglés I", "INGLES-I" e "ingles_i"
 * tienen la misma clave, {@code ingles-i}. Como el sistema viejo.
 */
public final class NameKeys {

	/** Las marcas que quedan sueltas al descomponer una letra con tilde. */
	private static final Pattern MARKS = Pattern.compile("\\p{M}+");

	/** Una tira de espacios, guiones y guiones bajos cuenta como un separador. */
	private static final Pattern SEPARATORS = Pattern.compile("[\\s_-]+");

	private static final Pattern EDGE_SEPARATORS = Pattern.compile("^-|-$");

	private NameKeys() {
	}

	/** @return la clave, o {@code null} si el nombre es {@code null} o no tiene más que separadores */
	public static String of(String name) {
		if (name == null) {
			return null;
		}
		String withoutMarks = MARKS.matcher(Normalizer.normalize(name, Normalizer.Form.NFD)).replaceAll("");
		String key = EDGE_SEPARATORS.matcher(
				SEPARATORS.matcher(withoutMarks.toLowerCase(Locale.ROOT)).replaceAll("-")).replaceAll("");
		return key.isEmpty() ? null : key;
	}
}
