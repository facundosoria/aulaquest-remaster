package com.aulaquest.challenges.application;

import java.util.List;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.ChallengeResultStatus;

/**
 * Los intentos de recuperación no cuentan para el resultado, como en el viejo
 * ({@code ec/progress/service/ProgressRules.java:263-267}). La excepción son los resultados que ya estaban aprobados
 * gracias a uno cuando contaban: esos no pierden el aprobado y se siguen calculando como antes
 * ({@code PLAN.md} §11 n.º 835).
 */
final class RecoveryPass {

	private RecoveryPass() {
	}

	/**
	 * Si el aprobado de este resultado se lo dio una recuperación: la fecha de aprobado es la del cierre de una, o no
	 * queda ningún normal aprobado que lo explique. Se pregunta antes de cambiar el intento, con el resultado bloqueado.
	 */
	static boolean gave(Attempts attempts, Result result) {
		if (result.status() != ChallengeResultStatus.PASSED) {
			return false;
		}
		return attempts.existsByChallengeIdAndStudentIdAndKindAndClosedAt(result.challengeId(), result.studentId(),
				AttemptKind.RECOVERY, result.firstPassedAt())
				|| !attempts.existsByChallengeIdAndStudentIdAndKindAndPassedTrueAndAnnulledAtIsNull(result.challengeId(),
						result.studentId(), AttemptKind.NORMAL);
	}

	/** De los corregidos, los que cuentan. {@code kept}: si es uno de esos resultados. */
	static List<Attempt> counting(List<Attempt> graded, boolean kept) {
		return kept ? graded : graded.stream().filter(attempt -> !attempt.isRecovery()).toList();
	}
}
