package com.aulaquest.courses.spi.event;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.spi.StaffRole;

/** Una cuenta empezó a dar una cohorte (también al crearla: uno por cada docente). */
public record ProfessorAssigned(UUID organizationId, UUID cohortId, UUID accountId, StaffRole role,
		Instant occurredAt) {
}
