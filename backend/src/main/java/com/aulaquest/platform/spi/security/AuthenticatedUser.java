package com.aulaquest.platform.spi.security;

import java.util.Set;
import java.util.UUID;

/**
 * Quién hace el pedido. Los permisos se leen de la base en cada pedido, no del token: quitarle un
 * permiso a alguien o cerrarle la sesión tiene efecto en el acto.
 *
 * @param passwordChangeRequired entró con una clave que le eligió otro: hasta cambiarla solo puede
 *     usar los endpoints marcados con {@link AllowedBeforePasswordChange}
 * @param termsPending venció el plazo para aceptar los términos: solo puede usar lo marcado con
 *     {@link AllowedBeforeTerms} y su intento abierto ({@link AllowedForOpenAttempt})
 */
public record AuthenticatedUser(UUID accountId, UUID organizationId, UUID sessionId, String role,
		Set<String> permissions, boolean passwordChangeRequired, boolean termsPending) {

	public AuthenticatedUser(UUID accountId, UUID organizationId, UUID sessionId, String role, Set<String> permissions,
			boolean passwordChangeRequired) {
		this(accountId, organizationId, sessionId, role, permissions, passwordChangeRequired, false);
	}

	public AuthenticatedUser {
		permissions = Set.copyOf(permissions);
	}

	public boolean has(String permission) {
		return permissions.contains(permission);
	}
}
