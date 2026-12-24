package com.aulaquest.challenges.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.domain.rules.CourseGrade;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.courses.spi.StudentFinalStatus;
import org.springframework.data.domain.Page;

/** La planilla de una cohorte: las columnas y una página de filas. */
public record GradesheetView(List<Column> challenges, Page<Row> students) {

	public record Column(UUID id, String title, boolean mandatory, ChallengeStatus status) {
	}

	/** {@code finalStatus}: la condición que cargó el docente, o {@code null}. No sale de la nota final. */
	public record Row(UUID accountId, String firstNames, String lastNames, String studentNumber, Instant enrolledAt,
			BigDecimal finalScore, CourseGrade.Status finalGradeStatus, StudentFinalStatus finalStatus, List<Cell> cells) {
	}

	/**
	 * @param title como {@code mandatory}, solo en la fila propia: el personal los tiene en las columnas, y el alumno no
	 *            puede pedir un desafío archivado
	 * @param attemptId el intento que da la nota, o {@code null}
	 * @param attempts los normales que usó, sin anulados ni cancelados
	 * @param corrected si la nota que cuenta la puso o cambió el docente
	 */
	public record Cell(UUID challengeId, String title, Boolean mandatory, CourseGrade.CellStatus status, BigDecimal countedScore, UUID attemptId,
			int attempts, boolean gradingPending, boolean corrected, GradeNotice gradeNotice) {
	}
}
