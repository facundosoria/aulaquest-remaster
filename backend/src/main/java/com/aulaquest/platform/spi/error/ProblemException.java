package com.aulaquest.platform.spi.error;

import java.util.Map;
import java.util.Objects;

/**
 * La forma en que cualquier módulo rechaza una operación: un tipo del catálogo y un detalle escrito
 * para el usuario. La traduce a HTTP el único manejador, en {@code platform.api.error}.
 *
 * <p>Se lanza directamente o desde una subclase con nombre propio; no se crean fábricas estáticas
 * por caso.
 */
public class ProblemException extends RuntimeException {

	private final ProblemKind type;
	private final Map<String, Object> properties;

	public ProblemException(ProblemKind type, String detail) {
		this(type, detail, Map.of());
	}

	/** @param properties datos extra que el front necesita para reaccionar; salen en la respuesta */
	public ProblemException(ProblemKind type, String detail, Map<String, Object> properties) {
		super(detail);
		this.type = Objects.requireNonNull(type);
		this.properties = Map.copyOf(properties);
	}

	public ProblemKind type() {
		return type;
	}

	public Map<String, Object> properties() {
		return properties;
	}
}
