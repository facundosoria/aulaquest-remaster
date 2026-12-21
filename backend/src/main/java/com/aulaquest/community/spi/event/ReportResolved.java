package com.aulaquest.community.spi.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Un moderador resolvió o descartó un reporte. Resolver uno cierra con el mismo resultado y las mismas notas los
 * demás pendientes sobre lo mismo ({@code ReportModerationService.java:385-400} del viejo): se publica un evento por
 * cada reporte que se cerró, cada uno con su {@code reporterId}.
 *
 * @param reporterId quien había reportado
 * @param resolvedBy el moderador
 */
public record ReportResolved(UUID organizationId, UUID cohortId, UUID postId, String postTitle, UUID reportId,
		UUID reporterId, ReportOutcome status, UUID resolvedBy, Instant occurredAt) {
}
