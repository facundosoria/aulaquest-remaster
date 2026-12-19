package com.aulaquest.reporting.domain.risk;

import java.time.Instant;
import java.util.Objects;

/**
 * Lo que se sabe de un alumno en una cohorte para calcular su riesgo. Un alumno sin actividad tiene
 * todo en cero y {@code lastActivityAt} vacío.
 *
 * @param attempts intentos entregados
 * @param challengesPassed desafíos aprobados
 * @param challengesFailed desafíos fallados sin intentos que queden
 * @param livesExhausted veces que agotó las vidas
 * @param lastActivityAt la última actividad, o {@code null} si no tuvo ninguna
 * @param enrolledAt cuándo se inscribió
 */
public record StudentProgress(int attempts, int challengesPassed, int challengesFailed, int livesExhausted,
		Instant lastActivityAt, Instant enrolledAt) {

	public StudentProgress {
		if (attempts < 0 || challengesPassed < 0 || challengesFailed < 0 || livesExhausted < 0) {
			throw new IllegalArgumentException("Los contadores de actividad no pueden ser negativos");
		}
		Objects.requireNonNull(enrolledAt, "La fecha de inscripción es obligatoria");
	}

	/** Un alumno inscripto en ese momento y sin ninguna actividad. */
	public static StudentProgress withoutActivity(Instant enrolledAt) {
		return new StudentProgress(0, 0, 0, 0, null, enrolledAt);
	}

	/** Los desafíos ya resueltos: aprobados más fallados. Uno abierto no cuenta. */
	public int settled() {
		return challengesPassed + challengesFailed;
	}
}
