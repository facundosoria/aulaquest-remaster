package com.aulaquest.practical.domain.port;

/**
 * Lo que puede salir mal al hablar con GitHub. Se arma solo con el motivo y el status HTTP: no lleva causa ni nada
 * de la respuesta, para que ningún token llegue a un error o a un log.
 */
public class GitHostException extends RuntimeException {

	public enum Reason {
		/** La GitHub App no está configurada en la instalación. */
		NOT_CONFIGURED,
		/** No responde, tarda más que el tiempo configurado o contesta algo que no se esperaba. */
		UNAVAILABLE,
		/** El repositorio, el commit o el archivo pedido no existe para la instalación. */
		NOT_FOUND,
		/** {@code main} no está en el commit sobre el que se quería escribir. */
		CONFLICT
	}

	private final Reason reason;

	/** @param status el de la respuesta, o {@code null} si no hubo respuesta */
	public GitHostException(Reason reason, Integer status) {
		super("GitHub: " + reason + (status == null ? "" : " (status " + status + ")"));
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}
}
