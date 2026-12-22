package com.aulaquest.ai.domain;

import java.util.Set;

/**
 * Quién puede qué en {@code ai}: la única clase que lo dice. El administrador ve y cambia los ajustes y ve el
 * consumo (en el viejo, {@code llm.consumption.read} y {@code .write}, {@code platform/registry/services.yml:972-985});
 * el alumno usa el tutor ({@code :1940-1946}). Proveedor, modelo y clave no se manejan por la API: nadie tiene
 * un permiso para eso.
 */
public final class AiAccess {

	/** Ver y cambiar los ajustes de IA de la organización. */
	public static final String SETTINGS_MANAGE = "ai.settings.manage";
	/** Ver el consumo de la organización. */
	public static final String USAGE_READ = "ai.usage.read";
	/** Escribirle al tutor y ver la conversación propia. */
	public static final String TUTOR_USE = "ai.tutor.use";

	private AiAccess() {
	}

	/** @param role {@code "ADMIN"}, {@code "GESTOR"}, {@code "PROFESSOR"} o {@code "STUDENT"} */
	public static Set<String> permissionsOf(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(SETTINGS_MANAGE, USAGE_READ);
			case "STUDENT" -> Set.of(TUTOR_USE);
			default -> Set.of();
		};
	}
}
