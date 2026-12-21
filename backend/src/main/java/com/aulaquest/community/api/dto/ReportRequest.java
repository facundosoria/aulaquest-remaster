package com.aulaquest.community.api.dto;

import com.aulaquest.community.domain.ReportReason;

/** Un reporte: el motivo y, hasta 500 caracteres, una descripción; con {@code OTHER} es obligatoria. */
public record ReportRequest(ReportReason reason, String description) {
}
