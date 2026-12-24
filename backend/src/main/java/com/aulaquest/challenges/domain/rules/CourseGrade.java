package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * La nota final de un alumno en una cohorte, a partir de una celda por desafío. La del viejo, que el dueño confirmó el
 * 2026-12-24: promedio de las notas que cuentan de los desafíos obligatorios, con aprobación en 60
 * ({@code services/engine-challenge/src/main/resources/application.properties:136-137},
 * {@code ec/progress/model/CourseGrade.java:74-77}). Un desafío sin nota no entra al promedio, no vale 0
 * ({@code :117-130}); dos decimales, al más cercano ({@code :129}).
 *
 * <p>El estado se decide en el orden del viejo ({@code :87-115}): sin empezar si no empezó ningún desafío, obligatorio u
 * optativo; en curso si no hay obligatorios, si hay algo en corrección en <b>cualquiera</b> o si queda un obligatorio sin
 * empezar o en curso; recién ahí, aprobado o desaprobado según la nota. Sin ninguna nota con todo resuelto, desaprobado.
 *
 * @param finalScore de 0 a 100 con dos decimales, o {@code null} si ningún obligatorio tiene nota
 */
public record CourseGrade(BigDecimal finalScore, Status status) {

	/** Con cuánto se aprueba la cursada. */
	public static final BigDecimal APPROVAL = BigDecimal.valueOf(60);

	public enum Status {
		NOT_STARTED,
		IN_PROGRESS,
		APPROVED,
		FAILED
	}

	/** Cómo está el alumno en un desafío. */
	public enum CellStatus {
		NOT_STARTED,
		IN_PROGRESS,
		PASSED,
		FAILED
	}

	/**
	 * @param score la nota que cuenta, o {@code null} si no hay
	 * @param gradingPending si tiene un intento en corrección
	 */
	public record Cell(boolean mandatory, CellStatus status, BigDecimal score, boolean gradingPending) {

		public Cell {
			Objects.requireNonNull(status);
		}
	}

	public static CourseGrade of(List<Cell> cells) {
		List<Cell> mandatory = cells.stream().filter(Cell::mandatory).toList();
		BigDecimal score = average(mandatory);
		return new CourseGrade(score, status(cells, mandatory, score));
	}

	private static Status status(List<Cell> cells, List<Cell> mandatory, BigDecimal score) {
		if (cells.stream().allMatch(cell -> cell.status() == CellStatus.NOT_STARTED && !cell.gradingPending())) {
			return Status.NOT_STARTED;
		}
		boolean open = mandatory.stream().anyMatch(
				cell -> cell.status() == CellStatus.NOT_STARTED || cell.status() == CellStatus.IN_PROGRESS);
		if (mandatory.isEmpty() || open || cells.stream().anyMatch(Cell::gradingPending)) {
			return Status.IN_PROGRESS;
		}
		return score != null && score.compareTo(APPROVAL) >= 0 ? Status.APPROVED : Status.FAILED;
	}

	private static BigDecimal average(List<Cell> cells) {
		List<BigDecimal> scores = cells.stream().map(Cell::score).filter(Objects::nonNull).toList();
		if (scores.isEmpty()) {
			return null;
		}
		return scores.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
				.divide(BigDecimal.valueOf(scores.size()), 2, RoundingMode.HALF_UP);
	}
}
