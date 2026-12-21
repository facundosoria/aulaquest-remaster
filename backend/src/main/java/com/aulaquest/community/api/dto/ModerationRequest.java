package com.aulaquest.community.api.dto;

import com.aulaquest.community.domain.ModerationKind;

/**
 * Una acción de moderación: {@code HIDE}, {@code RESTORE}, {@code CLOSE}, {@code REOPEN}, {@code LOCK} o
 * {@code UNLOCK}. Ocultar, cerrar y bloquear piden motivo (hasta 500); las otras lo aceptan. Las tres últimas son solo
 * de publicaciones; el sello docente va en {@code /validation}.
 */
public record ModerationRequest(ModerationKind action, String reason) {
}
