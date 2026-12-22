package com.aulaquest.ai.infrastructure;

import java.util.Set;

import com.aulaquest.ai.domain.AiAccess;
import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

/** Los permisos de {@code ai} por rol: los que dice {@link AiAccess}. */
@Component
class AiPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return AiAccess.permissionsOf(role);
	}
}
