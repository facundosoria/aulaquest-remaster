package com.aulaquest.community.domain;

import java.util.UUID;

/**
 * Qué publicaciones de una cohorte entran en un listado. Las borradas nunca; las ocultas, solo si quien mira
 * modera o es su autor.
 *
 * @param forumId solo las de ese foro, o {@code null}
 * @param tagId solo las que llevan esa etiqueta, o {@code null}
 * @param viewerId quien mira
 * @param seesHidden si quien mira ve lo oculto de todos
 */
public record FeedFilter(UUID cohortId, UUID forumId, UUID tagId, FeedTab tab, UUID viewerId, boolean seesHidden) {
}
