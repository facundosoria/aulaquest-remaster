package com.aulaquest.community.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.community.application.ThreadDetails.CommentDetails;
import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.port.Answers;
import com.aulaquest.community.domain.port.Comments;
import com.aulaquest.community.domain.port.Posts;
import com.aulaquest.community.domain.rules.ContentLimits;
import com.aulaquest.community.spi.event.CommentPosted;
import com.aulaquest.community.spi.event.ContentType;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los comentarios de una publicación o de una respuesta (no hay comentarios de comentarios), hasta
 * {@link ContentLimits#MAX_COMMENTS_PER_TARGET} por cada una: el comentario 101 es 409 {@code community-limit}. El tope
 * se cuenta con lo comentado bloqueado, así que dos comentarios a la vez no se pasan. Comentar no cambia lo último
 * que se movió del hilo.
 */
@Service
public class CommentService {

	private final Posts posts;
	private final Answers answers;
	private final Comments comments;
	private final ContentLocks locks;
	private final CommunityAccess access;
	private final ThreadViews views;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public CommentService(Posts posts, Answers answers, Comments comments, ContentLocks locks, CommunityAccess access,
			ThreadViews views, ApplicationEventPublisher events, PlatformTransactionManager transactions, Clock clock) {
		this.posts = posts;
		this.answers = answers;
		this.comments = comments;
		this.locks = locks;
		this.access = access;
		this.views = views;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/** Comenta una publicación que no está bloqueada. */
	public CommentDetails commentOnPost(AuthenticatedUser user, UUID postId, String rawBody) {
		String body = ContentLimits.comment(rawBody);
		return transaction.execute(status -> {
			ContentLocks.Locked locked = locks.post(postId);
			Post post = locked.post();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			requireAcceptsComments(post);
			if (post.commentsCount() >= ContentLimits.MAX_COMMENTS_PER_TARGET) {
				throw limit("La publicación");
			}
			Instant now = now();
			Comment comment = comments.saveAndFlush(new Comment(post.cohortId(), post.id(), null, user.accountId(), body, now));
			post.commentAdded(ContentLimits.MAX_COMMENTS_PER_TARGET);
			posts.saveAndFlush(post);
			events.publishEvent(new CommentPosted(user.organizationId(), post.cohortId(), post.id(), post.title(),
					comment.id(), ContentType.POST, post.authorId(), user.accountId(), now));
			return views.comment(comment);
		});
	}

	/** Comenta una respuesta, en una publicación que no está bloqueada. */
	public CommentDetails commentOnAnswer(AuthenticatedUser user, UUID answerId, String rawBody) {
		String body = ContentLimits.comment(rawBody);
		return transaction.execute(status -> {
			ContentLocks.Locked locked = locks.answer(answerId, false);
			Post post = locked.post();
			Answer answer = locked.answer();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), answer);
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			requireAcceptsComments(post);
			if (answer.commentsCount() >= ContentLimits.MAX_COMMENTS_PER_TARGET) {
				throw limit("La respuesta");
			}
			Instant now = now();
			Comment comment = comments.saveAndFlush(new Comment(post.cohortId(), post.id(), answer.id(), user.accountId(), body, now));
			answer.commentAdded(ContentLimits.MAX_COMMENTS_PER_TARGET);
			answers.saveAndFlush(answer);
			events.publishEvent(new CommentPosted(user.organizationId(), post.cohortId(), post.id(), post.title(),
					comment.id(), ContentType.ANSWER, answer.authorId(), user.accountId(), now));
			return views.comment(comment);
		});
	}

	/** Edita lo propio. No se edita en una publicación bloqueada ni un comentario que la moderación ocultó. */
	public CommentDetails update(AuthenticatedUser user, UUID commentId, String rawBody) {
		String body = ContentLimits.comment(rawBody);
		return transaction.execute(status -> {
			ContentLocks.Locked locked = locks.comment(commentId);
			Comment comment = locked.comment();
			CommunityAccess.Resolved resolved = authorize(user, locked);
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			ThreadGuards.requireNotHidden(comment.hidden());
			ThreadGuards.requireNotLocked(locked.post(), "La publicación está bloqueada: sus comentarios no se editan.");
			comment.edit(body, now());
			comments.saveAndFlush(comment);
			return views.comment(comment);
		});
	}

	/** Borra lo propio (borrado lógico): libera su lugar en el tope de comentarios. */
	public void delete(AuthenticatedUser user, UUID commentId) {
		transaction.executeWithoutResult(status -> {
			ContentLocks.Locked locked = locks.comment(commentId);
			Comment comment = locked.comment();
			CommunityAccess.Resolved resolved = authorize(user, locked);
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			ThreadGuards.requireNotHidden(comment.hidden());
			ThreadGuards.requireNotLocked(locked.post(), "La publicación está bloqueada: sus comentarios no se borran.");
			comment.delete(now());
			comments.saveAndFlush(comment);
			if (comment.isOnAnswer()) {
				locked.answer().commentRemoved();
				answers.saveAndFlush(locked.answer());
			} else {
				locked.post().commentRemoved();
				posts.saveAndFlush(locked.post());
			}
		});
	}

	/** Quién es, qué ve y que es el autor: antes de cualquier regla del estado. */
	private CommunityAccess.Resolved authorize(AuthenticatedUser user, ContentLocks.Locked locked) {
		CommunityAccess.Resolved resolved = access.resolveForWrite(locked.post().cohortId(), user);
		ThreadGuards.requireCanPost(resolved.standing());
		ThreadGuards.requireVisible(resolved.standing(), user.accountId(), locked.post());
		if (locked.answer() != null) {
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), locked.answer());
		}
		ThreadGuards.requireVisible(resolved.standing(), user.accountId(), locked.comment());
		ThreadGuards.requireAuthor(locked.comment().authorId(), user.accountId());
		return resolved;
	}

	private static void requireAcceptsComments(Post post) {
		if (!post.acceptsCommentsAndVotes()) {
			throw ThreadGuards.notOpen(post, "La publicación está bloqueada: no recibe comentarios.");
		}
	}

	private static ProblemException limit(String what) {
		return new ProblemException(ProblemType.COMMUNITY_LIMIT,
				what + " ya tiene " + ContentLimits.MAX_COMMENTS_PER_TARGET + " comentarios.",
				Map.of("limit", ContentLimits.MAX_COMMENTS_PER_TARGET));
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
