package com.aulaquest.practical.domain;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;

import static com.aulaquest.practical.domain.PracticalPermissions.ATTEMPTS_SELF;
import static com.aulaquest.practical.domain.PracticalPermissions.CONTENT_MANAGE_ALL;
import static com.aulaquest.practical.domain.PracticalPermissions.CONTENT_READ;
import static com.aulaquest.practical.domain.PracticalPermissions.CONTENT_WRITE;
import static com.aulaquest.practical.domain.PracticalPermissions.GIT_MANAGE;
import static com.aulaquest.practical.domain.PracticalPermissions.SUBMISSIONS_READ;

/**
 * La única regla de acceso de {@code practical} ({@code spec.md}, "Quién puede qué"): qué permisos tiene cada rol y
 * qué puede hacer con ellos según su papel en la cohorte del desafío.
 *
 * <p>Los roles son los del sistema viejo, con sus permisos en {@code platform/registry/services.yml}
 * ({@code reg}): la integración Git de la organización era del administrador ({@code reg:2702-2708}); leer y editar
 * desafíos, del docente ({@code reg:1897-1910}); guardar, entregar y ver su espacio, del alumno
 * ({@code reg:1862-1868}, {@code :2073-2079}, {@code :2119-2125}); leer correcciones, del docente
 * ({@code reg:1925-1931}).
 *
 * @param role su papel en la cohorte, si la da
 * @param permissions los de su sesión
 */
public record PracticalAccess(Optional<StaffRole> role, Set<String> permissions) {

	public PracticalAccess {
		permissions = Set.copyOf(permissions);
	}

	/** @param role {@code "ADMIN"}, {@code "GESTOR"}, {@code "PROFESSOR"} o {@code "STUDENT"} */
	public static Set<String> permissionsOf(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(GIT_MANAGE, CONTENT_READ, CONTENT_WRITE, CONTENT_MANAGE_ALL, SUBMISSIONS_READ);
			case "GESTOR", "PROFESSOR" -> Set.of(CONTENT_READ, CONTENT_WRITE, SUBMISSIONS_READ);
			case "STUDENT" -> Set.of(ATTEMPTS_SELF);
			default -> Set.of();
		};
	}

	/** Conectar, ver y desconectar el GitHub de la organización: no depende de ninguna cohorte. */
	public static boolean canManageGit(Set<String> permissions) {
		return permissions.contains(GIT_MANAGE);
	}

	/** Cualquier papel, también solo lectura; el administrador, sin papel. */
	public boolean canReadContent() {
		return (has(CONTENT_READ) && role.isPresent()) || has(CONTENT_MANAGE_ALL);
	}

	/** Editar y verificar: papel de gestor o docente, o el administrador. */
	public boolean canWriteContent() {
		return (has(CONTENT_WRITE) && role.map(StaffRole::canWrite).orElse(false)) || has(CONTENT_MANAGE_ALL);
	}

	/** Las entregas de otros, con sus archivos y su salida: cualquier papel, o el administrador. */
	public boolean canReadSubmissions() {
		return (has(SUBMISSIONS_READ) && role.isPresent()) || has(CONTENT_MANAGE_ALL);
	}

	/** Su propio espacio y sus entregas: quien llama además comprueba que el intento sea suyo. */
	public boolean canUseOwnAttempts() {
		return has(ATTEMPTS_SELF);
	}

	private boolean has(String permission) {
		return permissions.contains(permission);
	}
}
