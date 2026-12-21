package com.aulaquest.community.api.dto;

/** El texto de una respuesta (hasta 30.000) o de un comentario (hasta 1.000), en Markdown. */
public record BodyRequest(String body) {
}
