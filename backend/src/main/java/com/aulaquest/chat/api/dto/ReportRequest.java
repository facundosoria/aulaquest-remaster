package com.aulaquest.chat.api.dto;

import com.aulaquest.chat.domain.ReportReason;

/** Reportar un mensaje: el motivo y un comentario (obligatorio con {@code OTHER}). */
public record ReportRequest(ReportReason reason, String comment) {
}
