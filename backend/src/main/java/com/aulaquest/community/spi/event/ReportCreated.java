package com.aulaquest.community.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Un miembro reportó una publicación, una respuesta o un comentario.
 *
 * @param reporterId quien reportó: quien escucha no avisa a quien causó el hecho
 */
public record ReportCreated(UUID organizationId, UUID cohortId, UUID postId, String postTitle, UUID reportId,
		ContentType contentType, UUID contentId, UUID reporterId, Instant occurredAt) {
}
