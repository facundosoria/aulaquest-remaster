package com.aulaquest.chat.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

import static com.aulaquest.chat.domain.ChatPermissions.MODERATION_ALL;
import static com.aulaquest.chat.domain.ChatPermissions.MODERATION_WRITE;
import static com.aulaquest.chat.domain.ChatPermissions.ROOMS_USE;

/**
 * Los permisos de {@code chat} por rol: usar el chat, los cuatro (filtrado por ser miembro de la sala); moderar, el
 * administrador, el gestor y el docente (filtrado por el papel en la cohorte); moderar toda la organización, solo el
 * administrador. El viejo no dejaba usar el chat al administrador ni al gestor; acá usa el chat quien es miembro de la
 * sala por su papel o su inscripción, tenga el rol que tenga.
 */
@Component
class ChatPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(ROOMS_USE, MODERATION_WRITE, MODERATION_ALL);
			case "GESTOR", "PROFESSOR" -> Set.of(ROOMS_USE, MODERATION_WRITE);
			case "STUDENT" -> Set.of(ROOMS_USE);
			default -> Set.of();
		};
	}
}
