package com.aulaquest.community.api.dto;

import com.aulaquest.community.domain.ReportStatus;

/** Cómo se cierra un reporte: {@code RESOLVED} o {@code DISMISSED}, con notas de 1 a 500 caracteres. */
public record ResolveReportRequest(ReportStatus status, String notes) {
}
