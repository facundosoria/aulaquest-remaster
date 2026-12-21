package com.aulaquest.community.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

import static com.aulaquest.community.domain.CommunityPermissions.COHORTS_OVERSEE;
import static com.aulaquest.community.domain.CommunityPermissions.FORUMS_WRITE;
import static com.aulaquest.community.domain.CommunityPermissions.MODERATION_READ;
import static com.aulaquest.community.domain.CommunityPermissions.MODERATION_WRITE;
import static com.aulaquest.community.domain.CommunityPermissions.POSTS_READ;
import static com.aulaquest.community.domain.CommunityPermissions.POSTS_WRITE;

/**
 * Los permisos de {@code community} por rol, del catálogo viejo ({@code platform/registry/services.yml}, sección
 * {@code community-service}): leer y escribir, los cuatro (filtrados por miembro de la cohorte); los foros, la
 * moderación y su registro, el administrador, el gestor y el docente (filtrados por papel); entrar como personal
 * a cualquier cohorte, el administrador y el gestor.
 *
 * <p>El viejo daba ocultar y resolver reportes también al alumno, por el alumno moderador; sin alumnos
 * moderadores en esta spec (van a {@code community-moderadores}), no.
 */
@Component
class CommunityPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN", "GESTOR" -> Set.of(POSTS_READ, POSTS_WRITE, FORUMS_WRITE, MODERATION_WRITE, MODERATION_READ,
					COHORTS_OVERSEE);
			case "PROFESSOR" -> Set.of(POSTS_READ, POSTS_WRITE, FORUMS_WRITE, MODERATION_WRITE, MODERATION_READ);
			case "STUDENT" -> Set.of(POSTS_READ, POSTS_WRITE);
			default -> Set.of();
		};
	}
}
