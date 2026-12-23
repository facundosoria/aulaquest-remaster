package com.aulaquest.theoretical.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

import static com.aulaquest.theoretical.domain.TheoreticalPermissions.ATTEMPTS_GRADE;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.ATTEMPTS_READ;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.ATTEMPTS_SELF;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.COMPOSITIONS_READ;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.COMPOSITIONS_READ_ALL;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.COMPOSITIONS_WRITE;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.QUESTIONS_READ;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.QUESTIONS_WRITE;

/**
 * Los permisos de {@code theoretical} por rol, del catálogo viejo ({@code reg:1400-1501}): banco, composición
 * y respuestas, el gestor y el docente (filtrados por papel); el administrador, solo leer composiciones y
 * respuestas, en cualquier cohorte; su intento, el alumno.
 */
@Component
class TheoreticalPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(COMPOSITIONS_READ_ALL);
			case "GESTOR", "PROFESSOR" -> Set.of(QUESTIONS_READ, QUESTIONS_WRITE, COMPOSITIONS_READ, COMPOSITIONS_WRITE,
					ATTEMPTS_READ, ATTEMPTS_GRADE);
			case "STUDENT" -> Set.of(ATTEMPTS_SELF);
			default -> Set.of();
		};
	}
}
