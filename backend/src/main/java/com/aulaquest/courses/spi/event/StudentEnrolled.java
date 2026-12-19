package com.aulaquest.courses.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Un alumno quedó validado en una cohorte: desde ahora la cursa. */
public record StudentEnrolled(UUID organizationId, UUID cohortId, UUID accountId, UUID enrollmentId,
		Instant occurredAt) {
}
