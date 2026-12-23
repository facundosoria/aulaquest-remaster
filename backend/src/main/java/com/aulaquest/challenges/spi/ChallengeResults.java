package com.aulaquest.challenges.spi;

import java.util.List;
import java.util.UUID;

/** Los resultados de un alumno, de la organización del hilo, para otro módulo. Lee lo que hay en la base. */
public interface ChallengeResults {

	/** Uno por desafío en que tiene intentos; los desafíos sin intentos no aparecen. */
	List<StudentChallengeResult> ofStudent(UUID cohortId, UUID studentId);

	/**
	 * Cuántos intentos corregidos tiene el alumno en la cohorte: también los de recuperación y los que cerró el
	 * vencimiento; no los abiertos ni los cancelados. Un corregido no deja de serlo: el total no baja.
	 */
	int gradedAttempts(UUID cohortId, UUID studentId);
}
