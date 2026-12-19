package com.aulaquest.platform.spi.error;

import java.net.URI;

/**
 * Catálogo único de los {@code type} de error que emite la API (Problem Details, RFC 9457).
 *
 * <p>El {@code type} es lo único de un error pensado para que lo lea el front, así que es contrato:
 * un tipo nuevo se agrega acá, en la sección de su módulo, y nunca se le cambia el significado a uno
 * publicado. Cada tipo tiene un solo status.
 */
public enum ProblemType {

	// --- Transversales ---
	VALIDATION_ERROR("validation-error", 400, "Solicitud inválida"),
	UNAUTHENTICATED("unauthenticated", 401, "Sin sesión válida"),
	FORBIDDEN("forbidden", 403, "Acceso denegado"),
	/** También lo que es de otra organización: para quien no tiene acceso, el recurso no existe. */
	NOT_FOUND("not-found", 404, "Recurso no encontrado"),
	METHOD_NOT_ALLOWED("method-not-allowed", 405, "Método no permitido"),
	NOT_ACCEPTABLE("not-acceptable", 406, "Formato no disponible"),
	/** Conflicto de negocio: recargar no lo resuelve. */
	CONFLICT("conflict", 409, "Conflicto"),
	/** Otra operación llegó primero: recargar y reintentar lo resuelve. */
	CONCURRENT_MODIFICATION("concurrent-modification", 409, "Modificación concurrente"),
	UNSUPPORTED_MEDIA_TYPE("unsupported-media-type", 415, "Tipo de contenido no soportado"),
	/** Nunca lleva detalle interno. */
	INTERNAL_ERROR("internal-error", 500, "Error interno"),
	SERVICE_UNAVAILABLE("service-unavailable", 503, "Servicio no disponible");

	private static final String PREFIX = "urn:aulaquest:problem:";

	private final String code;
	private final int status;
	private final String title;

	ProblemType(String code, int status, String title) {
		this.code = code;
		this.status = status;
		this.title = title;
	}

	public String code() {
		return code;
	}

	public int status() {
		return status;
	}

	public String title() {
		return title;
	}

	public URI uri() {
		return URI.create(PREFIX + code);
	}
}
