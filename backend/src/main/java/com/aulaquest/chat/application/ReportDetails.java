package com.aulaquest.chat.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.chat.domain.ReportReason;
import com.aulaquest.chat.domain.ReportStatus;

/**
 * Un reporte con el mensaje reportado, como lo ve quien pide: el moderador ve el texto entero; quien reportó, el que
 * ve de cualquier mensaje (un oculto, sin texto).
 *
 * @param comment el que escribió quien reportó; nulo si no puso
 * @param resolvedBy quién lo cerró; nulo mientras está pendiente
 * @param resolutionNotes las notas con que lo cerró; nulo mientras está pendiente
 */
public record ReportDetails(UUID id, UUID roomId, UUID cohortId, ReportStatus status, ReportReason reason, String comment,
		RoomDetails.Person reporter, MessageDetails message, String resolutionNotes, RoomDetails.Person resolvedBy,
		Instant resolvedAt, Instant createdAt) {
}
