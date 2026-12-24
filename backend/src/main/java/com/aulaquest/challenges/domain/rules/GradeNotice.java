package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;

import com.aulaquest.challenges.spi.ChallengeKind;

/**
 * El aviso que acompaña a una nota cuando la ve el personal. La nota automática de un práctico es orientativa: el
 * código del alumno corre junto a las pruebas y puede falsearla ({@code grading-confianza/spec.md}, "Lo que esto no
 * garantiza").
 */
public enum GradeNotice {
	ORIENTATIVE;

	/**
	 * El único punto que decide si va el aviso: para el personal, en un práctico y con una nota automática.
	 *
	 * @param staff si quien mira es el personal de la cohorte; al alumno no le llega
	 * @param byTeacher si la nota que se muestra la puso el docente al corregir
	 * @return el aviso, o {@code null} si no corresponde
	 */
	public static GradeNotice of(ChallengeKind kind, BigDecimal score, boolean staff, boolean byTeacher) {
		return staff && !byTeacher && kind == ChallengeKind.PRACTICAL && score != null ? ORIENTATIVE : null;
	}
}
