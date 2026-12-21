package com.aulaquest.community.api.dto;

import java.util.List;
import java.util.UUID;

/** El orden de los foros: todos los de la cohorte, archivados incluidos, una sola vez cada uno. */
public record ForumOrderRequest(List<UUID> forumIds) {
}
