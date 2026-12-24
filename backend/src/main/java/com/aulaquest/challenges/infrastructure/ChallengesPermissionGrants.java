package com.aulaquest.challenges.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

import static com.aulaquest.challenges.domain.ChallengesPermissions.ATTEMPTS_SELF;
import static com.aulaquest.challenges.domain.ChallengesPermissions.CHALLENGES_MANAGE_ALL;
import static com.aulaquest.challenges.domain.ChallengesPermissions.CHALLENGES_READ;
import static com.aulaquest.challenges.domain.ChallengesPermissions.CHALLENGES_WRITE;
import static com.aulaquest.challenges.domain.ChallengesPermissions.RESULTS_CORRECT;
import static com.aulaquest.challenges.domain.ChallengesPermissions.RESULTS_READ;

/**
 * Los permisos de {@code challenges} por rol, del catálogo viejo ({@code platform/registry/services.yml:2192-2346}):
 * leer y escribir desafíos y ver resultados, el administrador, el gestor y el docente (filtrados por
 * papel); el administrador, en cualquier cohorte; abrir y entregar, el alumno. Corregir notas, el gestor y el docente,
 * no el administrador ({@code challenges-notas/spec.md}, pregunta 2).
 */
@Component
class ChallengesPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(CHALLENGES_READ, CHALLENGES_WRITE, CHALLENGES_MANAGE_ALL, RESULTS_READ);
			case "GESTOR", "PROFESSOR" -> Set.of(CHALLENGES_READ, CHALLENGES_WRITE, RESULTS_READ, RESULTS_CORRECT);
			case "STUDENT" -> Set.of(ATTEMPTS_SELF);
			default -> Set.of();
		};
	}
}
