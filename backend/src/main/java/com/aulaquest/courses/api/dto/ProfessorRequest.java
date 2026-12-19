package com.aulaquest.courses.api.dto;

import java.util.UUID;

import com.aulaquest.courses.domain.ProfessorAssignment;
import com.aulaquest.courses.spi.StaffRole;

/** @param role {@code GESTOR}, {@code PROFESSOR} o {@code PROFESSOR_READ_ONLY} */
public record ProfessorRequest(UUID accountId, StaffRole role) {

	public ProfessorAssignment toAssignment() {
		return new ProfessorAssignment(accountId, role);
	}
}
