package com.aulaquest.grader.container;

/**
 * Falló la máquina (Docker), no el trabajo: no se manda resultado y el lease vence. El mensaje nombra el paso y nunca
 * repite lo que dijo el demonio.
 */
public final class ContainerException extends Exception {

	private static final long serialVersionUID = 1L;

	public ContainerException(String message) {
		super(message);
	}

	ContainerException(String message, Throwable cause) {
		super(message, cause);
	}
}
