package com.aulaquest.platform.spi.json;

/**
 * Toda lectura de JSON con el {@code JsonMapper} de la aplicación rechaza un texto o un nombre de campo con U+0000,
 * que PostgreSQL no puede guardar ({@code PLAN.md} §11 n.º 221), y también un surrogate suelto ({@link LoneSurrogate}). Quien lee algo que puede traerlo y lo limpia antes de
 * guardar lo dice en su lector: {@code mapper.readerFor(X.class).withAttribute(NulText.ALLOWED, true)}.
 */
public final class NulText {

	/** El atributo de Jackson que apaga el rechazo en ese lector. */
	public static final String ALLOWED = "aulaquest.json.nulAllowed";

	private NulText() {
	}
}
