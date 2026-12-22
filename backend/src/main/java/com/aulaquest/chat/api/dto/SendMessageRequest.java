package com.aulaquest.chat.api.dto;

/**
 * Un mensaje: el texto plano (hasta 2.000 caracteres, ver {@code MessageText}) y, si se quiere poder reintentar sin
 * duplicar, un id propio de hasta 80 caracteres.
 */
public record SendMessageRequest(String clientMessageId, String body) {
}
