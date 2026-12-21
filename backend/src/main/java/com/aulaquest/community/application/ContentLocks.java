package com.aulaquest.community.application;

import java.util.UUID;

import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.Forum;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.port.Answers;
import com.aulaquest.community.domain.port.Comments;
import com.aulaquest.community.domain.port.Posts;
import com.aulaquest.community.domain.port.RowLocks;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.stereotype.Component;

/**
 * Los bloqueos de fila de toda escritura en un hilo, en el orden de {@link RowLocks}: el foro para compartir (un foro
 * archivado no recibe nada), la publicación, la respuesta y el comentario. Todo se relee con el bloqueo puesto: lo
 * que decide cada operación (estado, aceptada, contadores, si ya está borrado) se ve como está después de
 * esperar, y la hora se toma después de esto, y después de lo que se le pregunte a {@code courses}
 * ({@link CommunityAccess#resolveForWrite}).
 *
 * <p>La publicación se toma para actualizar si la operación cambia algo de ella (contadores, aceptada, estado,
 * texto) y para compartir si solo decide con su estado y cambia una respuesta: así votar o comentar respuestas
 * distintas no se espera entre sí, pero una publicación que se bloquea o se cierra se ordena antes o después de
 * cada una. Lo que se pide primero sin bloqueo (la fila de la que se saca el id de lo que hay que bloquear) solo
 * da ids que no cambian.
 */
@Component
class ContentLocks {

	/** Lo que quedó bloqueado; lo que la operación no toca es {@code null}. */
	record Locked(Forum forum, Post post, Answer answer, Comment comment) {
	}

	private final Posts posts;
	private final Answers answers;
	private final Comments comments;
	private final RowLocks locks;

	ContentLocks(Posts posts, Answers answers, Comments comments, RowLocks locks) {
		this.posts = posts;
		this.answers = answers;
		this.comments = comments;
		this.locks = locks;
	}

	/** El foro, para compartir: publicar una pregunta nueva. */
	Forum forum(UUID forumId) {
		return locks.lockForumShared(forumId)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe ese foro."));
	}

	/** El foro (compartido) y la publicación (para actualizar). */
	Locked post(UUID postId) {
		Post found = posts.findById(postId).orElseThrow(ThreadGuards::postNotFound);
		Forum forum = locks.lockForumShared(found.forumId()).orElseThrow(ThreadGuards::postNotFound);
		Post post = locks.lockPost(postId).orElseThrow(ThreadGuards::postNotFound);
		return new Locked(forum, post, null, null);
	}

	/**
	 * El foro, la publicación (para actualizar si {@code postExclusive}, si no para compartir) y la respuesta.
	 */
	Locked answer(UUID answerId, boolean postExclusive) {
		Answer foundAnswer = answers.findById(answerId).orElseThrow(ThreadGuards::answerNotFound);
		return withAnswer(foundAnswer.postId(), answerId, postExclusive);
	}

	/** Lo de la publicación o la respuesta que tiene el comentario, y el comentario. */
	Locked comment(UUID commentId) {
		Comment foundComment = comments.findById(commentId).orElseThrow(ThreadGuards::commentNotFound);
		Locked parent = foundComment.isOnAnswer() ? withAnswer(foundComment.postId(), foundComment.answerId(), false)
				: post(foundComment.postId());
		Comment comment = locks.lockComment(commentId).orElseThrow(ThreadGuards::commentNotFound);
		return new Locked(parent.forum(), parent.post(), parent.answer(), comment);
	}

	private Locked withAnswer(UUID postId, UUID answerId, boolean postExclusive) {
		Post found = posts.findById(postId).orElseThrow(ThreadGuards::postNotFound);
		Forum forum = locks.lockForumShared(found.forumId()).orElseThrow(ThreadGuards::postNotFound);
		Post post = (postExclusive ? locks.lockPost(postId) : locks.lockPostShared(postId))
				.orElseThrow(ThreadGuards::postNotFound);
		Answer answer = locks.lockAnswer(answerId).orElseThrow(ThreadGuards::answerNotFound);
		return new Locked(forum, post, answer, null);
	}
}
