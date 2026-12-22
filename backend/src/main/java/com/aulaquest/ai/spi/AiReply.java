package com.aulaquest.ai.spi;

/**
 * La respuesta, ya limpia. Es <b>texto</b> no confiable: nunca se interpreta como HTML. {@code toString} no la
 * muestra.
 *
 * @param truncated si se cortó en 8.000 caracteres
 * @param inputTokens lo que se anotó como entrada, ya acotado
 * @param outputTokens lo que se anotó como salida, ya acotado
 */
public record AiReply(String text, boolean truncated, int inputTokens, int outputTokens) {

	@Override
	public String toString() {
		return "AiReply[texto oculto, truncated=" + truncated + "]";
	}
}
