package com.aulaquest.chat.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.chat.domain.ModerationKind;

/**
 * Un registro de moderación, como lo ve quien modera la cohorte, con el mensaje entero.
 *
 * @param reportId el reporte que se resolvió o descartó; nulo al ocultar y al restaurar
 * @param reason el motivo de ocultar o las notas de la resolución; nulo al restaurar
 */
public record ModerationActionDetails(UUID id, ModerationKind action, RoomDetails.Person moderator,
		MessageDetails message, UUID reportId, String reason, Instant createdAt) {
}
