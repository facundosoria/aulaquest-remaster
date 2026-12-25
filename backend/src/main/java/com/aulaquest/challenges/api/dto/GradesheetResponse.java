package com.aulaquest.challenges.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.application.GradesheetView;
import com.aulaquest.challenges.domain.rules.CourseGrade;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.courses.spi.StudentFinalStatus;
import com.aulaquest.platform.spi.page.PageResponse;
import com.fasterxml.jackson.annotation.JsonInclude;

/** La planilla de la cohorte: las columnas y una página de alumnos. */
public record GradesheetResponse(List<Column> challenges, PageResponse<Row> students) {

	public record Column(UUID id, String title, boolean mandatory, ChallengeStatus status) {
	}

	public record Row(UUID accountId, String firstNames, String lastNames, String studentNumber, Instant enrolledAt,
			BigDecimal finalScore, CourseGrade.Status finalGradeStatus, StudentFinalStatus finalStatus, List<Cell> cells) {

		public static Row of(GradesheetView.Row row) {
			return new Row(row.accountId(), row.firstNames(), row.lastNames(), row.studentNumber(), row.enrolledAt(),
					row.finalScore(), row.finalGradeStatus(), row.finalStatus(), row.cells().stream().map(Cell::of).toList());
		}
	}

	/**
	 * {@code gradeNotice}: solo para el personal y junto a la nota automática de un práctico. {@code title} y
	 * {@code mandatory}: solo en la fila propia.
	 */
	public record Cell(UUID challengeId, @JsonInclude(JsonInclude.Include.NON_NULL) String title,
			@JsonInclude(JsonInclude.Include.NON_NULL) Boolean mandatory, CourseGrade.CellStatus status, BigDecimal countedScore, UUID attemptId,
			int attempts, boolean gradingPending, boolean corrected,
			@JsonInclude(JsonInclude.Include.NON_NULL) GradeNotice gradeNotice) {

		static Cell of(GradesheetView.Cell cell) {
			return new Cell(cell.challengeId(), cell.title(), cell.mandatory(), cell.status(), cell.countedScore(), cell.attemptId(), cell.attempts(),
					cell.gradingPending(), cell.corrected(), cell.gradeNotice());
		}
	}

	public static GradesheetResponse of(GradesheetView view) {
		return new GradesheetResponse(view.challenges().stream()
				.map(c -> new Column(c.id(), c.title(), c.mandatory(), c.status())).toList(),
				PageResponse.of(view.students(), Row::of));
	}
}
