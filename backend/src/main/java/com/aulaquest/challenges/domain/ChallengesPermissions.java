package com.aulaquest.challenges.domain;

/**
 * Los permisos de este módulo (seis en vez de los veinte {@code engine-challenge.*} del viejo,
 * {@code reg:2192-2346}). Qué rol trae cada uno lo dice {@code ChallengesPermissionGrants}; en qué
 * cohorte vale, el papel ({@link ChallengesAccess}).
 */
public final class ChallengesPermissions {

	/** Ver los desafíos de una cohorte donde tiene papel ({@code engine-challenge.challenge.read}). */
	public static final String CHALLENGES_READ = "challenges.challenges.read";
	/** Crear, editar, publicar y archivar donde tiene papel de escritura ({@code engine-challenge.challenge.write}). */
	public static final String CHALLENGES_WRITE = "challenges.challenges.write";
	/** Todo lo anterior y los resultados, en cualquier cohorte de la organización (el administrador). */
	public static final String CHALLENGES_MANAGE_ALL = "challenges.challenges.manage-all";
	/** Ver los resultados y los intentos de los alumnos donde tiene papel. */
	public static final String RESULTS_READ = "challenges.results.read";
	/** Corregir la nota de un intento donde tiene papel de escritura; el administrador, no (decidido por el dueño). */
	public static final String RESULTS_CORRECT = "challenges.results.correct";
	/** Ver los desafíos publicados de su cohorte, abrir, entregar y ver lo suyo (el alumno). */
	public static final String ATTEMPTS_SELF = "challenges.attempts.self";

	private ChallengesPermissions() {
	}
}
