package com.aulaquest.courses.application;

import java.time.LocalDate;

/** Lo que se cambia de una cohorte. Un campo en {@code null} queda como estaba. */
public record CohortChanges(LocalDate startDate, LocalDate endDate, String displayName,
		LocalDate enrollmentStartDate, LocalDate enrollmentDeadline, Integer maxStudents) {
}
