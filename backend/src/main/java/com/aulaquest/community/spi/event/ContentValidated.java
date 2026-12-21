package com.aulaquest.community.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Un moderador le dio el sello docente a una publicación o a una respuesta. Se publica solo cuando el sello cambia
 * de no tener a tener: darlo de nuevo a lo que ya lo tiene, o quitarlo, no publica nada.
 *
 * @param contentType {@code POST} o {@code ANSWER}
 * @param authorId quien escribió lo validado
 * @param validatedBy el moderador
 */
public record ContentValidated(UUID organizationId, UUID cohortId, UUID postId, String postTitle,
		ContentType contentType, UUID contentId, UUID authorId, UUID validatedBy, Instant occurredAt) {
}
