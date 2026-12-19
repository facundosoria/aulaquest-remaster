package com.aulaquest.courses.domain;

import java.util.UUID;

import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/** Quién da una cohorte y con qué papel, antes de guardarlo. */
public record ProfessorAssignment(UUID accountId, StaffRole role) {

	public ProfessorAssignment {
		if (accountId == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Cada docente lleva su cuenta.");
		}
		if (role == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Cada docente lleva su papel en la cohorte.");
		}
	}
}
