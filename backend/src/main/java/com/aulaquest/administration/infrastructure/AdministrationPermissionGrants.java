package com.aulaquest.administration.infrastructure;

import java.util.Set;

import com.aulaquest.administration.domain.AdministrationPermissions;
import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

/**
 * El administrador ve y cambia los parámetros y los ajustes; el docente solo ve los parámetros. Los
 * ajustes los lee cualquiera con sesión, sin permiso. Como el sistema viejo.
 */
@Component
class AdministrationPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(AdministrationPermissions.PARAMETERS_READ, AdministrationPermissions.PARAMETERS_WRITE,
					AdministrationPermissions.SETTINGS_WRITE);
			case "PROFESSOR" -> Set.of(AdministrationPermissions.PARAMETERS_READ);
			default -> Set.of();
		};
	}
}
