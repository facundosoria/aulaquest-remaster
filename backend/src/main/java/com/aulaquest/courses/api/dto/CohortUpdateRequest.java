package com.aulaquest.courses.api.dto;

import java.time.LocalDate;

import com.aulaquest.courses.application.CohortChanges;

/** Un campo que no viene (o viene en {@code null}) queda como estaba. */
public record CohortUpdateRequest(LocalDate startDate, LocalDate endDate, String displayName,
		LocalDate enrollmentStartDate, LocalDate enrollmentDeadline, Integer maxStudents) {

	public CohortChanges toChanges() {
		return new CohortChanges(startDate, endDate, displayName, enrollmentStartDate, enrollmentDeadline, maxStudents);
	}
}
