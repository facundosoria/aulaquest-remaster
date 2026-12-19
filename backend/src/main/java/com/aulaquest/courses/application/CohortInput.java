package com.aulaquest.courses.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.domain.ProfessorAssignment;

/**
 * Lo que se pide al crear una cohorte. Quien la crea se suma a {@code professors} si no está.
 *
 * @param professors puede ser {@code null}: queda solo quien la crea
 */
public record CohortInput(UUID courseBaseId, LocalDate startDate, LocalDate endDate, String displayName,
		LocalDate enrollmentStartDate, LocalDate enrollmentDeadline, Integer maxStudents,
		List<ProfessorAssignment> professors) {
}
