package com.aulaquest.grading.application;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

/**
 * Quién del personal puede qué en {@code grading} (spec, "Quién puede qué"): los perfiles los ven el administrador, el
 * gestor y el docente; los trabajos de la organización, solo el administrador. El alumno, nada. Son los únicos dos
 * permisos del módulo; encolar y consultar un trabajo es de otro módulo por {@code grading.spi}, y el worker no es una
 * persona: tiene la credencial.
 *
 * <p>El viejo tenía doce ({@code platform/registry/services.yml:1681-1765}): los perfiles solo el docente
 * ({@code :1717-1723}) y las ejecuciones el administrador y el docente ({@code :1695-1701}).
 */
@Component
public class GradingAccess implements PermissionGrants {

	public static final String PROFILES_READ = "grading.profiles.read";
	public static final String JOBS_READ_ALL = "grading.jobs.read-all";

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(PROFILES_READ, JOBS_READ_ALL);
			case "GESTOR", "PROFESSOR" -> Set.of(PROFILES_READ);
			default -> Set.of();
		};
	}
}
