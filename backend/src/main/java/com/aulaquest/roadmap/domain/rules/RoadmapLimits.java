package com.aulaquest.roadmap.domain.rules;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Los topes de lo que entra al camino, todos 400 {@code validation-error}. Los textos se recortan y se cuentan en
 * caracteres (puntos de código, como cuenta {@code varchar(n)} en PostgreSQL: una sílaba hangul o un emoji es uno).
 *
 * <ul>
 *   <li>nombre de sección de 3 a 80, título de nodo de 2 a 80 y descripción de hasta 2.000
 *       ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/dtos/GraphValidation.java:11-30});</li>
 *   <li>enlace de hasta 2.000, leído con {@link URI}: solo {@code http} o {@code https} y con host. La lista de
 *       esquemas permitidos es nueva: el viejo no revisaba el enlace;</li>
 *   <li>posición de 0 a 999; hasta 50 secciones y 500 nodos por camino (nuevos: el viejo no tenía tope, {@code spec.md},
 *       criterio 2).</li>
 * </ul>
 */
public final class RoadmapLimits {

	public static final int MIN_SECTION_NAME = 3;
	public static final int MIN_NODE_TITLE = 2;
	public static final int MAX_NAME = 80;
	public static final int MAX_DESCRIPTION = 2_000;
	public static final int MAX_URL = 2_000;
	public static final int MAX_POSITION = 999;
	public static final int MAX_SECTIONS = 50;
	public static final int MAX_NODES = 500;

	private static final Set<String> URL_SCHEMES = Set.of("http", "https");

	private RoadmapLimits() {
	}

	/** El nombre de una sección: de 3 a 80, recortado. */
	public static String sectionName(String raw) {
		return named(raw, "El nombre de la sección", MIN_SECTION_NAME);
	}

	/** El título de un nodo: de 2 a 80, recortado. */
	public static String nodeTitle(String raw) {
		return named(raw, "El título del nodo", MIN_NODE_TITLE);
	}

	/** La descripción de un nodo, texto plano: hasta 2.000, recortada; vacía es sin descripción ({@code null}). */
	public static String description(String raw) {
		String text = optional(raw, "La descripción");
		if (text != null && length(text) > MAX_DESCRIPTION) {
			throw invalid("La descripción tiene como mucho " + MAX_DESCRIPTION + " caracteres.");
		}
		return text;
	}

	/** El enlace de un nodo: hasta 2.000, {@code http} o {@code https} con host; vacío es sin enlace ({@code null}). */
	public static String resourceUrl(String raw) {
		String url = optional(raw, "El enlace");
		if (url == null) {
			return null;
		}
		if (length(url) > MAX_URL) {
			throw invalid("El enlace tiene como mucho " + MAX_URL + " caracteres.");
		}
		URI uri;
		try {
			uri = new URI(url);
		} catch (URISyntaxException unreadable) {
			throw invalid("El enlace no es una dirección válida.");
		}
		if (uri.getScheme() == null || !URL_SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT))
				|| uri.isOpaque() || uri.getHost() == null || uri.getHost().isEmpty()) {
			throw invalid("El enlace es una dirección http o https con su host.");
		}
		return url;
	}

	/** La posición de una sección o de un nodo: de 0 a 999. */
	public static int position(Integer position) {
		if (position == null || position < 0 || position > MAX_POSITION) {
			throw invalid("La posición va de 0 a " + MAX_POSITION + ".");
		}
		return position;
	}

	/** Antes de agregar una sección a un camino que ya tiene {@code existing}. */
	public static void roomForSection(int existing) {
		if (existing >= MAX_SECTIONS) {
			throw invalid("Un camino tiene como mucho " + MAX_SECTIONS + " secciones.");
		}
	}

	/** Antes de agregar un nodo a un camino que ya tiene {@code existing}. */
	public static void roomForNode(int existing) {
		if (existing >= MAX_NODES) {
			throw invalid("Un camino tiene como mucho " + MAX_NODES + " nodos.");
		}
	}

	/** Cuántos caracteres cuenta PostgreSQL. */
	public static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	private static String named(String raw, String what, int min) {
		String text = optional(raw, what);
		if (text == null || length(text) < min || length(text) > MAX_NAME) {
			throw invalid(what + " va de " + min + " a " + MAX_NAME + " caracteres.");
		}
		return text;
	}

	private static String optional(String raw, String what) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		if (raw.indexOf('\0') >= 0) {
			throw invalid(what + " tiene un carácter que no se acepta.");
		}
		return raw.strip();
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
