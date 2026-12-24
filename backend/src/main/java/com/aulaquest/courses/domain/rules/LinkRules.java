package com.aulaquest.courses.domain.rules;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * El único punto que revisa la dirección de un enlace del material, por la lista de lo permitido: {@code http} o
 * {@code https}, con servidor, sin usuario ni clave, y hecha de caracteres ASCII visibles o de letras, marcas y
 * números de otros alfabetos. Se guarda como vino: no se recorta ni se completa.
 */
public final class LinkRules {

	public static final int MAX_URL = 2_048;

	private static final Set<String> SCHEMES = Set.of("http", "https");

	private LinkRules() {
	}

	public static String url(String raw) {
		if (raw == null || raw.isEmpty()) {
			throw invalid("El enlace es obligatorio.");
		}
		if (raw.codePointCount(0, raw.length()) > MAX_URL) {
			throw invalid("El enlace admite hasta " + MAX_URL + " caracteres.");
		}
		if (!raw.codePoints().allMatch(LinkRules::isAllowed)) {
			throw invalid("El enlace tiene espacios o un carácter que no se acepta.");
		}
		URI uri;
		try {
			uri = new URI(raw);
		} catch (URISyntaxException unreadable) {
			throw invalid("El enlace no es una dirección válida.");
		}
		if (uri.getScheme() == null || !SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT))
				|| uri.isOpaque() || uri.getHost() == null) {
			throw invalid("El enlace es una dirección http o https con su servidor.");
		}
		if (uri.getRawUserInfo() != null) {
			throw invalid("El enlace no puede llevar usuario ni clave.");
		}
		return raw;
	}

	private static boolean isAllowed(int point) {
		if (point < 128) {
			return point > ' ' && point < 127;
		}
		return Character.isLetterOrDigit(point) || Character.getType(point) == Character.NON_SPACING_MARK;
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
