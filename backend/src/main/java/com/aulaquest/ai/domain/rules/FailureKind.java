package com.aulaquest.ai.domain.rules;

/**
 * Por qué falló una llamada al proveedor. Es lo único que se sabe de la falla: nunca el cuerpo ni el mensaje que
 * devolvió, que pueden traer la clave.
 */
public enum FailureKind {
	/** No hay proveedor configurado: no se abrió ninguna conexión. */
	NOT_CONFIGURED,
	TIMEOUT, CONNECTION, HTTP_429, HTTP_5XX, HTTP_4XX, INVALID_REPLY
}
