package com.aulaquest.identity.api.dto;

import java.util.UUID;

/** @param id y {@code revision} los del borrador que se leyó; sin ninguno, se crea */
public record TermsDraftRequest(UUID id, Integer revision, String content, String summary) {
}
