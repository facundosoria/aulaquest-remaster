package com.aulaquest.courses.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Una cuenta dejó de dar una cohorte. */
public record ProfessorUnassigned(UUID organizationId, UUID cohortId, UUID accountId, Instant occurredAt) {
}
