package com.aulaquest.reporting.domain;

/**
 * Los permisos de este módulo, del catálogo del sistema viejo con el nombre del módulo nuevo
 * ({@code platform/registry/services.yml}, {@code backoffice.*}). Qué rol trae cada uno lo dice
 * {@code ReportingPermissionGrants}.
 */
public final class ReportingPermissions {

	/** Ver el panel de una cohorte donde está asignado ({@code backoffice.reports.read}). */
	public static final String REPORTS_READ = "reporting.reports.read";
	/** Ver el panel y las alertas de cualquier cohorte de la organización ({@code backoffice.org-reports.read}). */
	public static final String REPORTS_READ_ALL = "reporting.reports.read-all";
	/** Ver las alertas de sus cohortes ({@code backoffice.alerts.read}). */
	public static final String ALERTS_READ = "reporting.alerts.read";
	/** Umbrales, evaluar y cerrar alertas ({@code backoffice.alert-management.write}). */
	public static final String ALERTS_MANAGE = "reporting.alerts.manage";

	private ReportingPermissions() {
	}
}
