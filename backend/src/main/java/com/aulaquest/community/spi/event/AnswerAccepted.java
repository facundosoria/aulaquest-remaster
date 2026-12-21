package com.aulaquest.community.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Se aceptó una respuesta. No se publica al quitar la aceptación. */
public record AnswerAccepted(UUID organizationId, UUID cohortId, UUID postId, String postTitle, UUID answerId,
		UUID answerAuthorId, UUID acceptedBy, Instant occurredAt) {
}
