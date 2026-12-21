package com.aulaquest.community.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Una respuesta nueva en una publicación. */
public record AnswerPosted(UUID organizationId, UUID cohortId, UUID postId, String postTitle, UUID answerId,
		UUID postAuthorId, UUID answerAuthorId, Instant occurredAt) {
}
