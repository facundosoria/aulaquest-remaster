package com.aulaquest.community.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Un moderador ocultó una publicación, una respuesta o un comentario. Restaurarlo no publica nada.
 *
 * @param moderationActionId la línea del registro de moderación de esta acción
 * @param authorId quien escribió lo oculto
 * @param reason el motivo que dio el moderador (hasta 500)
 * @param hiddenBy el moderador: quien escucha no avisa a quien causó el hecho
 */
public record ContentHidden(UUID organizationId, UUID cohortId, UUID postId, String postTitle,
		UUID moderationActionId, ContentType contentType, UUID contentId, UUID authorId, String reason, UUID hiddenBy,
		Instant occurredAt) {
}
