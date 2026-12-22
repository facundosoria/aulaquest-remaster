package com.aulaquest.chat.api.dto;

import com.aulaquest.chat.domain.ReportStatus;

/** Cerrar un reporte: {@code RESOLVED} o {@code DISMISSED}, con notas. */
public record ResolveReportRequest(ReportStatus status, String notes) {
}
