package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;

import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.fasterxml.jackson.annotation.JsonInclude;

/** La nota antes o después de una revisión. {@code gradeNotice} solo va si corresponde y lo mira el personal. */
public record GradeResponse(BigDecimal score, boolean passed,
		@JsonInclude(JsonInclude.Include.NON_NULL) GradeNotice gradeNotice) {

	static GradeResponse of(GradeCorrector.Grade grade) {
		return new GradeResponse(grade.score(), grade.passed(), grade.gradeNotice());
	}
}
