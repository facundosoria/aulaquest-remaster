package com.aulaquest.ai.spi;

import com.aulaquest.platform.spi.error.ProblemKind;

/** Los tipos de error de {@code ai}. Ninguno lleva detalle del proveedor. */
public enum AiProblem implements ProblemKind {

	/** La IA o el tutor están apagados en la organización. */
	AI_DISABLED("ai-disabled", 403, "La IA está apagada"),
	/** Un tope del día o del desafío, o el freno por persona (una consulta en curso o varias fallas seguidas). Lleva {@code retryAfterSeconds} y el encabezado {@code Retry-After}. */
	AI_QUOTA_EXCEEDED("ai-quota-exceeded", 429, "Se llegó al tope de uso de IA"),
	/** Sin proveedor, cortacircuitos abierto, plazo vencido, error del proveedor, respuesta vacía o demasiadas
	 * llamadas a la vez (esta lleva {@code retryAfterSeconds}). */
	AI_UNAVAILABLE("ai-unavailable", 503, "La IA no está disponible"),
	/** El intento no es práctico, no está abierto o está en corrección. */
	TUTOR_NOT_AVAILABLE("tutor-not-available", 409, "El tutor no está disponible para este intento");

	private final String code;
	private final int status;
	private final String title;

	AiProblem(String code, int status, String title) {
		this.code = code;
		this.status = status;
		this.title = title;
	}

	@Override
	public String code() {
		return code;
	}

	@Override
	public int status() {
		return status;
	}

	@Override
	public String title() {
		return title;
	}
}
