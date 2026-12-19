package com.aulaquest.courses.spi.event;

import java.time.Instant;
import java.util.UUID;

/** Se retiró la inscripción validada de un alumno: deja de cursar la cohorte. */
public record StudentUnenrolled(UUID organizationId, UUID cohortId, UUID accountId, UUID enrollmentId,
		Instant occurredAt) {
}
