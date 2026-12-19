package com.aulaquest.courses.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.spi.StaffRole;

/** Un docente de la cohorte, con su nombre. Si la cuenta ya no existe, sin nombre ni email. */
public record ProfessorView(UUID accountId, String firstNames, String lastNames, String email, StaffRole role,
		Instant assignedAt) {
}
