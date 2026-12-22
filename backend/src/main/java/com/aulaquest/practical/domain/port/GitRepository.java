package com.aulaquest.practical.domain.port;

import com.aulaquest.practical.domain.rules.GitNames;

/**
 * Un repositorio de la cuenta de una instalación. No se arma con nombres que no tengan la forma de {@link GitNames}:
 * es lo que el adaptador pone en una URL.
 */
public record GitRepository(long installationId, String owner, String name) {

	public GitRepository {
		if (installationId <= 0 || !GitNames.isAccount(owner) || !GitNames.isRepository(name)) {
			throw new IllegalArgumentException("No es un repositorio de una instalación.");
		}
	}
}
