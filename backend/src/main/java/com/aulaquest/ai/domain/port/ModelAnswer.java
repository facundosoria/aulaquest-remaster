package com.aulaquest.ai.domain.port;

/**
 * Lo que devolvió el proveedor, sin limpiar: es contenido no confiable. El texto es
 * {@code null} si el modelo se negó a contestar. Los tokens son {@code null} si no los
 * informó.
 */
public record ModelAnswer(String text, Integer inputTokens, Integer outputTokens) {
}
