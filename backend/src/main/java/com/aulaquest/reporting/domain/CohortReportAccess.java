package com.aulaquest.reporting.domain;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;

import static com.aulaquest.reporting.domain.ReportingPermissions.REPORTS_READ_ALL;

/**
 * Quién ve los reportes de una cohorte: el panel y sus alertas. Es la única regla: el panel y el
 * filtro de alertas preguntan acá. Como el sistema viejo ({@code ReportScopeResolverImpl.scopeFor}):
 *
 * <ul>
 *   <li>con permiso sobre toda la organización (el administrador), cualquiera;</li>
 *   <li>una cuenta gestora, donde está asignada como gestor ({@code isManager});</li>
 *   <li>cualquier otra (el docente), donde tiene un papel, también de solo lectura ({@code isMember}).</li>
 * </ul>
 *
 * <p>El permiso de la acción ({@code reporting.reports.read} o {@code reporting.alerts.read}) lo
 * revisa antes el endpoint.
 */
public final class CohortReportAccess {

	private CohortReportAccess() {
	}

	/**
	 * @param accountRole el rol de la cuenta en la organización
	 * @param staffRole su papel en la cohorte, si la da
	 */
	public static boolean canSee(Set<String> permissions, String accountRole, Optional<StaffRole> staffRole) {
		if (permissions.contains(REPORTS_READ_ALL)) {
			return true;
		}
		if ("GESTOR".equals(accountRole)) {
			return staffRole.filter(role -> role == StaffRole.GESTOR).isPresent();
		}
		return staffRole.isPresent();
	}

	/** Si ve todas las cohortes de la organización, sin mirar el papel. */
	public static boolean seesAll(Set<String> permissions) {
		return permissions.contains(REPORTS_READ_ALL);
	}
}
