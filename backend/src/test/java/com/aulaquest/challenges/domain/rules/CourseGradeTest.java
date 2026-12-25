package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;
import java.util.List;

import com.aulaquest.challenges.domain.rules.CourseGrade.Cell;
import com.aulaquest.challenges.domain.rules.CourseGrade.CellStatus;
import org.junit.jupiter.api.Test;

import static com.aulaquest.challenges.domain.rules.CourseGrade.Status.APPROVED;
import static com.aulaquest.challenges.domain.rules.CourseGrade.Status.FAILED;
import static com.aulaquest.challenges.domain.rules.CourseGrade.Status.IN_PROGRESS;
import static com.aulaquest.challenges.domain.rules.CourseGrade.Status.NOT_STARTED;
import static org.assertj.core.api.Assertions.assertThat;

/** La nota final ({@code challenges-notas/spec.md}, criterios 1, 2 y 3). */
class CourseGradeTest {

	/** Criterio 1. */
	@Test
	void promedia_solo_los_obligatorios() {
		assertGrade("65.00", APPROVED, obligatorio(CellStatus.PASSED, "80"), obligatorio(CellStatus.FAILED, "50"),
				optativo(CellStatus.PASSED, "100"));
	}

	/** Criterio 2. */
	@Test
	void lo_no_rendido_no_baja_la_nota_y_deja_el_curso_en_curso() {
		assertGrade("80.00", IN_PROGRESS, obligatorio(CellStatus.PASSED, "80"), obligatorio(CellStatus.NOT_STARTED, null));
		assertGrade(null, NOT_STARTED, obligatorio(CellStatus.NOT_STARTED, null));
		assertGrade(null, NOT_STARTED);
		assertGrade(null, IN_PROGRESS, optativo(CellStatus.PASSED, "100"));
	}

	/** Criterio 3. */
	@Test
	void con_algo_abierto_o_en_correccion_no_hay_resultado_y_se_aprueba_con_60() {
		assertGrade("90.00", IN_PROGRESS, obligatorio(CellStatus.PASSED, "90"), obligatorio(CellStatus.IN_PROGRESS, null));
		// En corrección en un optativo también frena.
		assertGrade("90.00", IN_PROGRESS, obligatorio(CellStatus.PASSED, "90"),
				new Cell(false, CellStatus.IN_PROGRESS, null, true));
		assertGrade("90.00", IN_PROGRESS, new Cell(true, CellStatus.PASSED, new BigDecimal("90"), true));
		// Un optativo sin rendir no frena.
		assertGrade("90.00", APPROVED, obligatorio(CellStatus.PASSED, "90"), optativo(CellStatus.NOT_STARTED, null));
		assertGrade("59.99", FAILED, obligatorio(CellStatus.FAILED, "59.99"));
		assertGrade("60.00", APPROVED, obligatorio(CellStatus.FAILED, "60"));
	}

	@Test
	void redondea_al_mas_cercano_y_un_resuelto_sin_nota_no_entra() {
		assertGrade("66.67", APPROVED, obligatorio(CellStatus.PASSED, "100"), obligatorio(CellStatus.PASSED, "50"),
				obligatorio(CellStatus.FAILED, "50"));
		assertGrade("70.00", APPROVED, obligatorio(CellStatus.PASSED, "70"), obligatorio(CellStatus.FAILED, null));
		assertGrade(null, FAILED, obligatorio(CellStatus.FAILED, null));
	}

	private static Cell obligatorio(CellStatus status, String score) {
		return new Cell(true, status, score == null ? null : new BigDecimal(score), false);
	}

	private static Cell optativo(CellStatus status, String score) {
		return new Cell(false, status, score == null ? null : new BigDecimal(score), false);
	}

	private static void assertGrade(String score, CourseGrade.Status status, Cell... cells) {
		CourseGrade grade = CourseGrade.of(List.of(cells));
		assertThat(grade.status()).isEqualTo(status);
		if (score == null) {
			assertThat(grade.finalScore()).isNull();
		} else {
			assertThat(grade.finalScore()).hasToString(score);
		}
	}
}
