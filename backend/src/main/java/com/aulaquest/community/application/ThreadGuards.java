package com.aulaquest.community.application;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.CommunityStanding;
import com.aulaquest.community.domain.Forum;
import com.aulaquest.community.domain.Post;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Las revisiones que repiten todas las escrituras de un hilo, en un solo lugar y en este orden: quién es (403 o
 * 404 de {@link CommunityAccess}), si lo que toca se ve (404), si la cohorte y el foro admiten escribir (409), y
 * recién después las reglas de cada operación.
 */
final class ThreadGuards {

	private ThreadGuards() {
	}

	static ProblemException postNotFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa publicación.");
	}

	static ProblemException answerNotFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa respuesta.");
	}

	static ProblemException commentNotFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese comentario.");
	}

	/** Ver la comunidad lo puede cualquier miembro, también el docente de solo lectura. */
	static void requireCanRead(CommunityStanding standing) {
		if (!standing.canRead()) {
			throw CommunityAccess.forbidden();
		}
	}

	/** Publicar, responder, comentar, votar y reportar los puede cualquier miembro, también el docente de solo lectura. */
	static void requireCanPost(CommunityStanding standing) {
		if (!standing.canPost()) {
			throw CommunityAccess.forbidden();
		}
	}

	/** Lo borrado no existe; lo oculto solo existe para quien modera y para su autor. */
	static void requireVisible(CommunityStanding standing, UUID viewerId, Post post) {
		if (!standing.canSee(viewerId, post.authorId(), post.hidden(), post.deleted())) {
			throw postNotFound();
		}
	}

	static void requireVisible(CommunityStanding standing, UUID viewerId, Answer answer) {
		if (!standing.canSee(viewerId, answer.authorId(), answer.hidden(), answer.deleted())) {
			throw answerNotFound();
		}
	}

	static void requireVisible(CommunityStanding standing, UUID viewerId, Comment comment) {
		if (!standing.canSee(viewerId, comment.authorId(), comment.hidden(), comment.deleted())) {
			throw commentNotFound();
		}
	}

	/** La cohorte archivada y el foro archivado son de solo lectura: 409. */
	static void requireWritableIn(CommunityAccess.Resolved resolved, Forum forum) {
		CommunityAccess.requireWritable(resolved.standing());
		if (forum.archived()) {
			throw new ProblemException(ProblemType.CONFLICT, "El foro está archivado: no recibe cambios.");
		}
	}

	/** Cada uno edita y borra lo suyo; el personal oculta, no edita (403). */
	static void requireAuthor(UUID authorId, UUID accountId) {
		if (!authorId.equals(accountId)) {
			throw CommunityAccess.forbidden();
		}
	}

	/** Lo que la moderación ocultó, su autor no lo edita ni lo borra (409). */
	static void requireNotHidden(boolean hidden) {
		if (hidden) {
			throw new ProblemException(ProblemType.CONFLICT, "La moderación lo ocultó: no se edita ni se borra.");
		}
	}

	/** La publicación no admite lo que se le quiere sumar en su estado: 409 {@code post-not-open}, con el estado. */
	static ProblemException notOpen(Post post, String detail) {
		return new ProblemException(ProblemType.POST_NOT_OPEN, detail, Map.of("status", post.status().name()));
	}

	/** Una publicación bloqueada no se edita ni se acepta en ella (409). */
	static void requireNotLocked(Post post, String detail) {
		if (!post.authorCanEdit()) {
			throw new ProblemException(ProblemType.CONFLICT, detail);
		}
	}
}
