package com.aulaquest.courses.api.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.application.CohortInput;
import com.aulaquest.courses.domain.ProfessorAssignment;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * @param startDate no puede estar en el pasado (en la zona de la organización)
 * @param enrollmentDeadline el último día en que se puede inscribir; no después de {@code endDate}
 * @param professors opcional; quien crea la cohorte se suma si no está
 */
public record CohortCreateRequest(UUID courseBaseId, LocalDate startDate, LocalDate endDate, String displayName,
		LocalDate enrollmentStartDate, LocalDate enrollmentDeadline, Integer maxStudents,
		List<ProfessorRequest> professors) {

	public CohortInput toInput() {
		List<ProfessorAssignment> assignments = professors == null ? null : professors.stream().map(professor -> {
			if (professor == null) {
				throw new ProblemException(ProblemType.VALIDATION_ERROR, "Un docente de la lista viene vacío.");
			}
			return professor.toAssignment();
		}).toList();
		return new CohortInput(courseBaseId, startDate, endDate, displayName, enrollmentStartDate, enrollmentDeadline,
				maxStudents, assignments);
	}
}
