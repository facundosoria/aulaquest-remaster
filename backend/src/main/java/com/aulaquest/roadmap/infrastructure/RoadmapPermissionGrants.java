package com.aulaquest.roadmap.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import com.aulaquest.roadmap.domain.RoadmapPermissions;
import org.springframework.stereotype.Component;

/** Los permisos de {@code roadmap} por rol: la tabla está en {@link RoadmapPermissions#forRole}. */
@Component
class RoadmapPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return RoadmapPermissions.forRole(role);
	}
}
