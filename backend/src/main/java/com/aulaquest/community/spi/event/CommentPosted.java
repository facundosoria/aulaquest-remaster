package com.aulaquest.community.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Un comentario nuevo.
 *
 * @param targetType {@link ContentType#POST} o {@link ContentType#ANSWER}: lo comentado
 * @param targetAuthorId el autor de lo comentado
 */
public record CommentPosted(UUID organizationId, UUID cohortId, UUID postId, String postTitle, UUID commentId,
		ContentType targetType, UUID targetAuthorId, UUID commentAuthorId, Instant occurredAt) {
}
