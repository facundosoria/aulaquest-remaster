package com.aulaquest.courses.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Una cohorte activa quedó archivada: ya no cambia y su código quedó libre. */
public record CohortArchived(UUID organizationId, UUID cohortId, Instant occurredAt) {
}
