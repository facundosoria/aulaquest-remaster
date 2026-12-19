package com.aulaquest.economy.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

import static com.aulaquest.economy.domain.EconomyPermissions.ACCOUNTS_READ;
import static com.aulaquest.economy.domain.EconomyPermissions.ACCOUNTS_READ_ALL;
import static com.aulaquest.economy.domain.EconomyPermissions.ACCOUNTS_SELF;
import static com.aulaquest.economy.domain.EconomyPermissions.GRANTS_WRITE;
import static com.aulaquest.economy.domain.EconomyPermissions.GRANTS_WRITE_ALL;

/**
 * Los permisos de {@code economy} por rol, del catálogo viejo ({@code platform/registry/services.yml:1549-1662}):
 * el alumno ve lo suyo; el personal ve las cuentas de sus cohortes; el docente ajusta donde tiene
 * escritura (el gestor no, {@code services/accounting/src/main/resources/application.properties:100});
 * el administrador ve todo y ajusta en cualquier cohorte.
 */
@Component
class EconomyPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(ACCOUNTS_READ, ACCOUNTS_READ_ALL, GRANTS_WRITE, GRANTS_WRITE_ALL);
			case "GESTOR" -> Set.of(ACCOUNTS_READ);
			case "PROFESSOR" -> Set.of(ACCOUNTS_READ, GRANTS_WRITE);
			case "STUDENT" -> Set.of(ACCOUNTS_SELF);
			default -> Set.of();
		};
	}
}
