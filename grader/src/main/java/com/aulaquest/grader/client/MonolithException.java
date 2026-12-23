package com.aulaquest.grader.client;

/** Un pedido al monolito que no salió. El mensaje no lleva la credencial, el lease ni cuerpos. */
public final class MonolithException extends Exception {

	private static final long serialVersionUID = 1L;

	public enum Kind {
		/** 401: la credencial no es la del monolito. */
		UNAUTHORIZED,
		/** 404: el lease no vale o el trabajo no existe. */
		NOT_FOUND,
		/** 409: el trabajo ya terminó con otro resultado. */
		CLOSED,
		/** Una respuesta más grande que su tope. */
		TOO_LARGE,
		/** Otro status que repetir no cambia. */
		REFUSED,
		/** Una respuesta que no es la del contrato. */
		PROTOCOL,
		/** Red, plazo, corte, 429 o 5xx: repetir puede andar. */
		UNAVAILABLE
	}

	private final Kind kind;

	public MonolithException(Kind kind, String message) {
		super(message);
		this.kind = kind;
	}

	public Kind kind() {
		return kind;
	}
}
