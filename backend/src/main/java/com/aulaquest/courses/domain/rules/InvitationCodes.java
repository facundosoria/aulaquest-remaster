package com.aulaquest.courses.domain.rules;

import java.util.Locale;
import java.util.Optional;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;

/**
 * El código con el que un alumno se inscribe a una cohorte.
 *
 * <ul>
 *   <li>El generado tiene {@value #GENERATED_LENGTH} caracteres de {@value #ALPHABET}: sin {@code I},
 *       {@code O}, {@code 0} ni {@code 1}, que se confunden al dictarlo.</li>
 *   <li>Uno propio tiene de 1 a {@value #MAX_LENGTH} letras ASCII, dígitos, {@code -} o {@code _}.
 *       Es una lista de lo permitido: cualquier otro carácter (una tilde, una {@code ñ}, un espacio
 *       en el medio) lo deja afuera.</li>
 *   <li>Se guarda en mayúsculas y se compara sin los espacios de alrededor y sin mayúsculas.</li>
 * </ul>
 */
public final class InvitationCodes {

	public static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
	public static final int GENERATED_LENGTH = 10;
	public static final int MAX_LENGTH = 20;

	/** Se revisa antes de pasar a mayúsculas: {@code toUpperCase} convierte la {@code ı} turca en {@code I}. */
	private static final Pattern WELL_FORMED = Pattern.compile("[A-Za-z0-9_-]{1," + MAX_LENGTH + "}");

	private InvitationCodes() {
	}

	public static String generate(RandomGenerator random) {
		StringBuilder code = new StringBuilder(GENERATED_LENGTH);
		for (int i = 0; i < GENERATED_LENGTH; i++) {
			code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}

	/**
	 * El código como se guarda y se busca.
	 *
	 * @param raw como lo escribió alguien; puede ser {@code null}
	 * @return vacío si no es un código posible: al guardarlo es un error del pedido, y al buscarlo no
	 *     existe
	 */
	public static Optional<String> normalize(String raw) {
		if (raw == null) {
			return Optional.empty();
		}
		String stripped = raw.strip();
		if (!WELL_FORMED.matcher(stripped).matches()) {
			return Optional.empty();
		}
		return Optional.of(stripped.toUpperCase(Locale.ROOT));
	}
}
