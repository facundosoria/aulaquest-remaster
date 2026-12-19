package com.aulaquest.platform.spi.security;

import java.util.Set;
import java.util.UUID;

/**
 * Quién hace el pedido. Los permisos se leen de la base en cada pedido, no del token: quitarle un
 * permiso a alguien o cerrarle la sesión tiene efecto en el acto.
 *
 * @param passwordChangeRequired entró con una clave que le eligió otro: hasta cambiarla solo puede
 *     usar los endpoints marcados con {@link AllowedBeforePasswordChange}
 */
public record AuthenticatedUser(UUID accountId, UUID organizationId, UUID sessionId, String role,
		Set<String> permissions, boolean passwordChangeRequired) {

	public AuthenticatedUser {
		permissions = Set.copyOf(permissions);
	}

	public boolean has(String permission) {
		return permissions.contains(permission);
	}
}
