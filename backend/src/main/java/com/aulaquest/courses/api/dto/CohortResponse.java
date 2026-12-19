package com.aulaquest.courses.api.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.aulaquest.courses.application.CohortView;
import com.aulaquest.courses.spi.CohortStatus;

/**
 * @param invitationCode solo para el personal de la cohorte; {@code null} si no tiene o no le toca verlo
 * @param myRole {@code GESTOR}, {@code PROFESSOR}, {@code PROFESSOR_READ_ONLY}, {@code STUDENT} o {@code null}
 */
public record CohortResponse(UUID id, CourseBaseRef courseBase, String displayName, CohortStatus status,
		LocalDate startDate, LocalDate endDate, LocalDate enrollmentStartDate, LocalDate enrollmentDeadline,
		Integer maxStudents, String invitationCode, String myRole) {

	public record CourseBaseRef(UUID id, String name) {
	}

	public static CohortResponse of(CohortView view) {
		return new CohortResponse(view.id(), new CourseBaseRef(view.courseBaseId(), view.courseBaseName()),
				view.displayName(), view.status(), view.startDate(), view.endDate(), view.enrollmentStartDate(),
				view.enrollmentDeadline(), view.maxStudents(), view.invitationCode(), view.myRole());
	}
}
