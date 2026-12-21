package com.aulaquest.community.domain;

import java.util.Set;
import java.util.UUID;

import static com.aulaquest.community.domain.CommunityPermissions.FORUMS_WRITE;
import static com.aulaquest.community.domain.CommunityPermissions.MODERATION_READ;
import static com.aulaquest.community.domain.CommunityPermissions.MODERATION_WRITE;
import static com.aulaquest.community.domain.CommunityPermissions.POSTS_READ;
import static com.aulaquest.community.domain.CommunityPermissions.POSTS_WRITE;

/**
 * Qué puede hacer alguien en la comunidad de una cohorte: su papel, si la comunidad es de solo lectura y los
 * permisos de su sesión. Es la única regla de acceso de {@code community}: cada método exige el permiso de la
 * acción <em>y</em> el papel en la cohorte. {@code CommunityAccess} arma esto preguntándole a {@code courses}.
 *
 * <p>Como el viejo ({@code services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/cohorts/security/CohortPermissions.java:60-78}):
 * cualquier miembro, también el docente de solo lectura, publica, responde, comenta, vota y reporta; moderan y
 * arman foros el gestor y el docente de la cohorte y, en cualquier cohorte, el administrador y el gestor de la
 * organización ({@code CohortPermissionService.java:94-96}); el registro de moderación lo ve quien modera y el
 * docente de solo lectura ({@code CohortPermissions.java:77}).
 *
 * @param role su papel en la cohorte
 * @param readOnly si la cohorte está archivada: toda escritura es 409
 * @param permissions los de su sesión
 */
public record CommunityStanding(CommunityRole role, boolean readOnly, Set<String> permissions) {

	public CommunityStanding {
		permissions = Set.copyOf(permissions);
	}

	/** Ver la comunidad, sus foros y sus publicaciones. */
	public boolean canRead() {
		return has(POSTS_READ);
	}

	/** Publicar, responder, comentar, votar y reportar: cualquier miembro, también el docente de solo lectura. */
	public boolean canPost() {
		return has(POSTS_WRITE);
	}

	/** Ocultar, cerrar, bloquear, validar y resolver reportes: quien modera. */
	public boolean canModerate() {
		return role == CommunityRole.MODERATOR && has(MODERATION_WRITE);
	}

	/** Crear, editar, ordenar y archivar foros: quien modera. */
	public boolean canManageForums() {
		return role == CommunityRole.MODERATOR && has(FORUMS_WRITE);
	}

	/** El registro de moderación: quien modera y el docente de solo lectura. */
	public boolean canViewModeration() {
		return (role == CommunityRole.MODERATOR || role == CommunityRole.READ_ONLY_STAFF) && has(MODERATION_READ);
	}

	/**
	 * Si algo se ve: lo borrado, nadie; lo oculto, quien modera y su autor ({@code PostVisibilityService.java:105-107},
	 * {@code :117-120} del viejo).
	 */
	public boolean canSee(UUID viewerId, UUID authorId, boolean hidden, boolean deleted) {
		return !deleted && (!hidden || seesHidden() || viewerId.equals(authorId));
	}

	/** Si ve lo oculto: quien modera. */
	public boolean seesHidden() {
		return canModerate();
	}

	private boolean has(String permission) {
		return permissions.contains(permission);
	}
}
