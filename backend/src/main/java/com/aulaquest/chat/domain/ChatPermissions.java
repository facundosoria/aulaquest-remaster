package com.aulaquest.chat.domain;

/**
 * Los permisos de este módulo, tres en vez de los de {@code notifications} del viejo
 * ({@code services/notifications/notificaciones}, {@code platform/registry/services.yml:358-365}). Qué rol trae cada
 * uno lo dice {@code ChatPermissionGrants}; en qué sala vale, {@code ChatAccessRules}.
 */
public final class ChatPermissions {

	/** Usar el chat: leer y escribir en las salas de las que se es miembro, los directos, el bloqueo y lo leído. */
	public static final String ROOMS_USE = "chat.rooms.use";
	/** Reportes y ocultar mensajes, según el papel en la cohorte. */
	public static final String MODERATION_WRITE = "chat.moderation.write";
	/** Leer y moderar la sala de cualquier cohorte de la organización, sin ser miembro. */
	public static final String MODERATION_ALL = "chat.moderation.all";

	private ChatPermissions() {
	}
}
