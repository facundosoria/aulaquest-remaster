package com.aulaquest.platform.spi.json;

import tools.jackson.core.JsonParser;
import tools.jackson.core.exc.StreamReadException;

/**
 * Un texto o un nombre de campo con un surrogate suelto ("medio emoji"): no es un carácter y PostgreSQL lo guardaba
 * como "?" ({@code PLAN.md} §11 n.º 670). No lleva el texto, solo dónde estaba.
 */
public final class LoneSurrogate extends StreamReadException {

	private static final long serialVersionUID = 1L;

	private final String field;

	public LoneSurrogate(JsonParser parser, String field) {
		super(parser, "Un texto trae un surrogate suelto, que no se puede guardar");
		this.field = field;
	}

	/** El campo, como {@code options[1].text}, o vacío si no se puede nombrar sin repetir algo del pedido. */
	public String field() {
		return field;
	}
}
