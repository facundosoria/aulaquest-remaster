package com.aulaquest.courses.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Una cohorte pasó de borrador a activa: ya tiene código y acepta inscripciones. */
public record CohortActivated(UUID organizationId, UUID cohortId, Instant occurredAt) {
}
