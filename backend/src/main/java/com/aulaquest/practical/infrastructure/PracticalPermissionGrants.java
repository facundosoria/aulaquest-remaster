package com.aulaquest.practical.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import com.aulaquest.practical.domain.PracticalAccess;
import org.springframework.stereotype.Component;

/** Entrega a {@code identity} los permisos de {@code practical} por rol, que decide {@link PracticalAccess}. */
@Component
class PracticalPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return PracticalAccess.permissionsOf(role);
	}
}
