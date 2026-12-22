package com.aulaquest.practical.domain.rules;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * La ruta de un archivo que el alumno guarda o borra en su repositorio (spec, "Espacio de trabajo del alumno";
 * criterio 14). Es el único lugar que la revisa: nadie arma una ruta del alumno sin pasar por acá, porque el
 * constructor es el parser.
 *
 * <p>Se parte por {@code /} y se revisa segmento por segmento con la lista de lo permitido ({@code AGENTS.md}, "Cómo
 * se trabaja" n.º 7):
 *
 * <ul>
 *   <li>Relativa, de 1 a 255 bytes y de 1 a 32 niveles.</li>
 *   <li>Cada segmento, de uno o más caracteres de {@code [A-Za-z0-9._-]}, y nunca {@code .} ni {@code ..}. Lo que no
 *       está en la lista no entra: una barra invertida, dos puntos, un espacio, un carácter de control, un segmento
 *       vacío (la ruta absoluta, {@code a//b}, la barra final) o cualquier carácter que no sea ASCII. Como todo lo
 *       permitido es ASCII, los bytes de una ruta válida son sus caracteres.</li>
 *   <li>Ningún segmento termina en punto ni es un nombre de dispositivo de Windows ({@code CON}, {@code PRN},
 *       {@code AUX}, {@code NUL}, {@code COM0} a {@code COM9}, {@code LPT0} a {@code LPT9}), solo o con extensión y sin
 *       distinguir mayúsculas. Windows no los guarda con ese nombre, y {@code .git.} es para él la carpeta de Git, que
 *       Git tampoco acepta.</li>
 *   <li>El primer segmento no es {@code .github} (un alumno no agrega flujos de GitHub Actions a la cuenta de la
 *       organización) y ningún segmento es {@code .git}, comparados sin distinguir mayúsculas: en un disco que no las
 *       distingue, {@code .GitHub} es la misma carpeta. La spec pide rechazar {@code .git/} al principio; acá se
 *       rechaza en cualquier nivel, porque Git no acepta esa parte en un árbol.</li>
 * </ul>
 *
 * <i>Cambia:</i> el viejo revisaba con la lista de lo prohibido: rechazaba la barra inicial, la letra de unidad y el
 * segmento {@code ..}, y dejaba pasar todo lo demás
 * ({@code services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/dtos/validation/SafeRelativePathValidator.java:31-35}).
 *
 * @param value la ruta tal como llegó: revisada, no se normaliza
 */
public record WorkspacePath(String value) {

	public static final int MAX_BYTES = 255;
	public static final int MAX_DEPTH = 32;

	private static final String ALLOWED_BESIDES_LETTERS_AND_DIGITS = "._-";
	private static final String GIT_DIRECTORY = ".git";
	private static final String GITHUB_DIRECTORY = ".github";
	/** Los nombres que Windows reserva para dispositivos, también con una extensión. */
	private static final Set<String> WINDOWS_DEVICES = Stream.concat(Stream.of("con", "prn", "aux", "nul"),
			IntStream.rangeClosed(0, 9).boxed().flatMap(n -> Stream.of("com" + n, "lpt" + n)))
			.collect(Collectors.toUnmodifiableSet());

	/** @throws com.aulaquest.platform.spi.error.ProblemException 400 {@code validation-error} si no cumple */
	public WorkspacePath {
		check(value);
	}

	/** Lo mismo que el constructor, con el nombre de lo que hace. */
	public static WorkspacePath parse(String raw) {
		return new WorkspacePath(raw);
	}

	public List<String> segments() {
		return List.of(value.split("/"));
	}

	@Override
	public String toString() {
		return value;
	}

	private static void check(String raw) {
		if (raw == null || raw.isEmpty()) {
			throw Texts.invalid("Falta la ruta de un archivo.");
		}
		// Cada carácter ocupa al menos un byte: con más de 255 caracteres ya no entra, y no se recorre.
		if (raw.length() > MAX_BYTES) {
			throw Texts.invalid("La ruta de un archivo tiene como mucho " + MAX_BYTES + " bytes.");
		}
		int depth = 0;
		int start = 0;
		for (int i = 0; i <= raw.length(); i++) {
			if (i < raw.length() && raw.charAt(i) != '/') {
				continue;
			}
			String segment = raw.substring(start, i);
			checkSegment(segment);
			if (depth == 0 && segment.equalsIgnoreCase(GITHUB_DIRECTORY)) {
				throw Texts.invalid("La carpeta .github no se puede tocar.");
			}
			depth++;
			start = i + 1;
		}
		if (depth > MAX_DEPTH) {
			throw Texts.invalid("La ruta de un archivo tiene como mucho " + MAX_DEPTH + " niveles.");
		}
	}

	private static void checkSegment(String segment) {
		if (segment.isEmpty()) {
			throw Texts.invalid("La ruta de un archivo es relativa y no tiene partes vacías.");
		}
		if (!Texts.onlyAscii(segment, ALLOWED_BESIDES_LETTERS_AND_DIGITS)) {
			throw Texts.invalid("Cada parte de la ruta de un archivo lleva solo letras, dígitos, punto, guion y guion bajo.");
		}
		if (segment.equals(".") || segment.equals("..")) {
			throw Texts.invalid("La ruta de un archivo no lleva partes . ni ..");
		}
		if (segment.equalsIgnoreCase(GIT_DIRECTORY)) {
			throw Texts.invalid("La carpeta .git no se puede tocar.");
		}
		if (segment.endsWith(".")) {
			throw Texts.invalid("Una parte de la ruta de un archivo no termina en punto.");
		}
		int dot = segment.indexOf('.');
		String name = dot < 0 ? segment : segment.substring(0, dot);
		if (WINDOWS_DEVICES.contains(name.toLowerCase(Locale.ROOT))) {
			throw Texts.invalid("La ruta de un archivo no usa nombres reservados de Windows, como CON o NUL.");
		}
	}
}
