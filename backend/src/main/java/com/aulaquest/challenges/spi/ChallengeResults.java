package com.aulaquest.challenges.spi;

import java.util.List;
import java.util.UUID;

/** Los resultados de un alumno, de la organización del hilo, para otro módulo. Lee lo que hay en la base. */
public interface ChallengeResults {

	/** Uno por desafío en que tiene intentos; los desafíos sin intentos no aparecen. */
	List<StudentChallengeResult> ofStudent(UUID cohortId, UUID studentId);
}
