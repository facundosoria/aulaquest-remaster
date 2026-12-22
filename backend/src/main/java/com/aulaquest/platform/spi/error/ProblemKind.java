package com.aulaquest.platform.spi.error;

import java.net.URI;

/**
 * Un {@code type} de error de la API (Problem Details, RFC 9457): lo que {@link ProblemException} recibe.
 *
 * <p>Los transversales están en {@link ProblemType}. Un módulo declara los suyos en un enum propio de su
 * {@code spi} ({@code practical.spi.PracticalProblem}), sin tocar {@code platform}. El código es único en
 * toda la aplicación y, una vez publicado, no cambia de significado: lo cuida {@code ProblemCatalogTest}.
 */
public interface ProblemKind {

	/** En kebab-case, sin prefijo: {@code not-found}. */
	String code();

	/** El status HTTP: un tipo tiene uno solo. */
	int status();

	String title();

	default URI uri() {
		return URI.create("urn:aulaquest:problem:" + code());
	}
}
