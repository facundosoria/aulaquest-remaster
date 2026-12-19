package com.aulaquest.reporting.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

import static com.aulaquest.reporting.domain.ReportingPermissions.ALERTS_MANAGE;
import static com.aulaquest.reporting.domain.ReportingPermissions.ALERTS_READ;
import static com.aulaquest.reporting.domain.ReportingPermissions.REPORTS_READ;
import static com.aulaquest.reporting.domain.ReportingPermissions.REPORTS_READ_ALL;

/**
 * Los permisos de {@code reporting} por rol, con los paquetes del sistema viejo
 * ({@code platform/registry/services.yml}, {@code default_packs} de {@code backoffice.reports.read},
 * {@code backoffice.alerts.read}, {@code backoffice.org-reports.read} y
 * {@code backoffice.alert-management.write}). El alumno no ve reportes.
 */
@Component
class ReportingPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(REPORTS_READ, REPORTS_READ_ALL, ALERTS_READ, ALERTS_MANAGE);
			case "GESTOR" -> Set.of(REPORTS_READ);
			case "PROFESSOR" -> Set.of(REPORTS_READ, ALERTS_READ);
			default -> Set.of();
		};
	}
}
