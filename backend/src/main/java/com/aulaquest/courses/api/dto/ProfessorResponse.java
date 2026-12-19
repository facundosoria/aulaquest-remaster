package com.aulaquest.courses.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.application.ProfessorView;
import com.aulaquest.courses.spi.StaffRole;

public record ProfessorResponse(UUID accountId, String firstNames, String lastNames, String email, StaffRole role,
		Instant assignedAt) {

	public static ProfessorResponse of(ProfessorView view) {
		return new ProfessorResponse(view.accountId(), view.firstNames(), view.lastNames(), view.email(), view.role(),
				view.assignedAt());
	}
}
