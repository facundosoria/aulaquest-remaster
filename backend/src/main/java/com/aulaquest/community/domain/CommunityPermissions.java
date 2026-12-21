package com.aulaquest.community.domain;

/**
 * Los permisos de este módulo, nuevos y menos que los del viejo (seis en vez de diecisiete: varios eran uno por
 * acción del mismo miembro, {@code platform/registry/services.yml}, sección {@code community-service}). Qué rol trae
 * cada uno lo dice {@code CommunityPermissionGrants}; en qué cohorte vale, el papel ({@link CommunityStanding}).
 */
public final class CommunityPermissions {

	/** Ver la comunidad, los foros, las publicaciones y las etiquetas ({@code community.cohort.read}, {@code community.post.read}, {@code community.author.read}). */
	public static final String POSTS_READ = "community.posts.read";
	/** Publicar, responder, comentar, votar, reportar y editar lo propio ({@code community.post.write}, {@code answer.write}, {@code comment.write}, {@code vote.write}, {@code report.write}). */
	public static final String POSTS_WRITE = "community.posts.write";
	/** Crear, editar, ordenar y archivar foros ({@code community.forum.write}). */
	public static final String FORUMS_WRITE = "community.forums.write";
	/** Moderar, validar, ver y resolver reportes ({@code community.content.moderate}, {@code content.hide}, {@code report.read}, {@code report.resolve}). */
	public static final String MODERATION_WRITE = "community.moderation.write";
	/** Ver el registro de moderación ({@code community.audit.read}). */
	public static final String MODERATION_READ = "community.moderation.read";
	/** Entrar como personal a cualquier cohorte de la organización ({@code community.cohort-oversight.read}). */
	public static final String COHORTS_OVERSEE = "community.cohorts.oversee";

	private CommunityPermissions() {
	}
}
