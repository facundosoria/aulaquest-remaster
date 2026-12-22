package com.aulaquest.ai.domain.rules;

/**
 * Por qué falló una llamada al proveedor. Es lo único que se sabe de la falla: nunca el cuerpo ni el mensaje que
 * devolvió, que pueden traer la clave.
 */
public enum FailureKind {
	/** No hay proveedor configurado: no se abrió ninguna conexión. */
	NOT_CONFIGURED,
	TIMEOUT, CONNECTION, HTTP_429, HTTP_5XX,
	/** 401, 403, 404 y los demás 4xx: el proveedor no nos atiende, sea cual sea el pedido. */
	HTTP_4XX,
	/** 400, 413 o 422: el proveedor rechazó <b>este</b> pedido. */
	HTTP_REJECTED,
	/** Una respuesta que no se entiende o que quedó cortada. */
	INVALID_REPLY,
	/** Una respuesta bien formada cuyo texto está vacío o no deja nada después de limpiarlo. */
	EMPTY_REPLY
}
