package com.aulaquest.identity.domain;

import java.util.Set;

/** Los permisos de este módulo y qué rol trae cada uno. */
public final class IdentityPermissions {

	public static final String ACCOUNTS_READ = "identity.accounts.read";
	public static final String ACCOUNTS_CREATE = "identity.accounts.create";

	private IdentityPermissions() {
	}

	/**
	 * Hoy los permisos salen solo del rol. Los packs propios de cada organización y los permisos
	 * sueltos por usuario del sistema viejo llegan en otra spec, y cambian solo esta función.
	 */
	public static Set<String> of(Role role) {
		return switch (role) {
			case ADMIN -> Set.of(ACCOUNTS_READ, ACCOUNTS_CREATE);
			case GESTOR -> Set.of(ACCOUNTS_READ);
			case PROFESSOR, STUDENT -> Set.of();
		};
	}
}
