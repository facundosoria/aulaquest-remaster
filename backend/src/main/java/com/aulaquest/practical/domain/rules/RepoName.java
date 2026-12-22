package com.aulaquest.practical.domain.rules;

import java.util.UUID;

/**
 * El nombre del repositorio de un intento: {@code aq-} y el id del intento (spec, "Espacio de trabajo del alumno").
 * <i>Cambia:</i> el viejo le ponía el legajo del alumno
 * ({@code services/practical-challenge/src/main/java/ar/edu/utn/frc/tup/p4/services/RepositoryNamingService.java:186}).
 */
public final class RepoName {

	public static final String PREFIX = "aq-";

	private RepoName() {
	}

	/** 39 caracteres: {@code aq-} y el UUID en su forma de 36. */
	public static String of(UUID attemptId) {
		return PREFIX + attemptId;
	}
}
