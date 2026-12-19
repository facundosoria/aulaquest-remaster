package com.aulaquest.administration.domain;

/** Los permisos de este módulo. Qué rol trae cada uno lo dice {@code AdministrationPermissionGrants}. */
public final class AdministrationPermissions {

	public static final String PARAMETERS_READ = "administration.parameters.read";
	public static final String PARAMETERS_WRITE = "administration.parameters.write";
	public static final String SETTINGS_WRITE = "administration.settings.write";

	private AdministrationPermissions() {
	}
}
