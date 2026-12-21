package com.aulaquest.community.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.aulaquest.community.application.ThreadDetails.AcceptDetails;
import com.aulaquest.community.application.ThreadDetails.AnswerDetails;
import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.port.Answers;
import com.aulaquest.community.domain.port.Posts;
import com.aulaquest.community.domain.rules.ContentLimits;
import com.aulaquest.community.spi.event.AnswerAccepted;
import com.aulaquest.community.spi.event.AnswerPosted;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Las respuestas de una publicación y la respuesta aceptada. Responder solo se puede en una publicación abierta
 * ({@code AnswerService.java:159-161} del viejo); aceptar lo hace solo quien preguntó y nunca sobre lo propio
 * ({@code AnswerGuards.java:144-163}). Responder y aceptar toman la publicación para actualizar, y editar,
 * votar o comentar una respuesta la toman para compartir y toman la respuesta para actualizar ({@link ContentLocks}).
 * La hora se toma después de los bloqueos y de la pregunta a {@code courses}.
 */
@Service
public class AnswerService {

	private final Posts posts;
	private final Answers answers;
	private final ContentLocks locks;
	private final CommunityAccess access;
	private final ThreadViews views;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	public AnswerService(Posts posts, Answers answers, ContentLocks locks, CommunityAccess access, ThreadViews views,
			ApplicationEventPublisher events, PlatformTransactionManager transactions, Clock clock) {
		this.posts = posts;
		this.answers = answers;
		this.locks = locks;
		this.access = access;
		this.views = views;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/** Las respuestas a la vista, de a páginas: la aceptada primero y después por puntaje; cada una con sus comentarios. */
	public Page<AnswerDetails> list(AuthenticatedUser user, UUID postId, int page, int size) {
		Pageable pageable = Pages.request(page, size, Sort.unsorted());
		return readOnly.execute(status -> {
			Post post = posts.findById(postId).orElseThrow(ThreadGuards::postNotFound);
			CommunityAccess.Resolved resolved = access.resolve(post.cohortId(), user);
			ThreadGuards.requireCanRead(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			Page<Answer> found = answers.findThread(post.id(), resolved.standing().seesHidden(), user.accountId(),
					post.acceptedAnswerId() == null ? Answers.NONE : post.acceptedAnswerId(), pageable);
			return new PageImpl<>(views.answers(found.getContent(), post, resolved.standing(), user.accountId()),
					pageable, found.getTotalElements());
		});
	}

	/** Responde una publicación abierta. */
	public AnswerDetails create(AuthenticatedUser user, UUID postId, String rawBody) {
		String body = ContentLimits.body(rawBody);
		return transaction.execute(status -> {
			ContentLocks.Locked locked = locks.post(postId);
			Post post = locked.post();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			if (!post.acceptsAnswers()) {
				throw ThreadGuards.notOpen(post, "La publicación no recibe respuestas en su estado actual.");
			}
			Instant now = now();
			Answer answer = answers.saveAndFlush(new Answer(post.cohortId(), post.id(), user.accountId(), body, now));
			post.answerAdded();
			post.touch(now);
			posts.saveAndFlush(post);
			events.publishEvent(new AnswerPosted(user.organizationId(), post.cohortId(), post.id(), post.title(),
					answer.id(), post.authorId(), user.accountId(), now));
			return views.answer(answer, post, resolved.standing(), user.accountId());
		});
	}

	/** Edita lo propio. No se edita en una publicación bloqueada ni una respuesta que la moderación ocultó. */
	public AnswerDetails update(AuthenticatedUser user, UUID answerId, String rawBody) {
		String body = ContentLimits.body(rawBody);
		return transaction.execute(status -> {
			ContentLocks.Locked locked = locks.answer(answerId, false);
			Post post = locked.post();
			Answer answer = locked.answer();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), answer);
			ThreadGuards.requireAuthor(answer.authorId(), user.accountId());
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			ThreadGuards.requireNotHidden(answer.hidden());
			ThreadGuards.requireNotLocked(post, "La publicación está bloqueada: sus respuestas no se editan.");
			answer.edit(body, now());
			answers.saveAndFlush(answer);
			return views.answer(answer, post, resolved.standing(), user.accountId());
		});
	}

	/** Borra lo propio (borrado lógico). Si era la aceptada, la publicación vuelve a no tener aceptada. */
	public void delete(AuthenticatedUser user, UUID answerId) {
		transaction.executeWithoutResult(status -> {
			ContentLocks.Locked locked = locks.answer(answerId, true);
			Post post = locked.post();
			Answer answer = locked.answer();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), answer);
			ThreadGuards.requireAuthor(answer.authorId(), user.accountId());
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			ThreadGuards.requireNotHidden(answer.hidden());
			ThreadGuards.requireNotLocked(post, "La publicación está bloqueada: sus respuestas no se borran.");
			Instant now = now();
			answer.delete(now);
			post.answerDeleted(answer.id());
			answers.saveAndFlush(answer);
			posts.saveAndFlush(post);
		});
	}

	/**
	 * Quien preguntó acepta una respuesta ajena. Aceptar otra reemplaza a la anterior y aceptar la misma otra vez la
	 * quita ({@code AnswerAcceptance.java:143-161}); quitar la aceptación no publica nada y se puede hacer con
	 * cualquier respuesta aceptada, también la propia.
	 */
	public AcceptDetails accept(AuthenticatedUser user, UUID answerId) {
		return transaction.execute(status -> {
			ContentLocks.Locked locked = locks.answer(answerId, true);
			Post post = locked.post();
			Answer answer = locked.answer();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), answer);
			ThreadGuards.requireAuthor(post.authorId(), user.accountId());
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			ThreadGuards.requireNotLocked(post, "La publicación está bloqueada: no se acepta ninguna respuesta.");
			boolean alreadyAccepted = answer.id().equals(post.acceptedAnswerId());
			if (!alreadyAccepted && answer.authorId().equals(user.accountId())) {
				throw new ProblemException(ProblemType.CONFLICT, "No se acepta una respuesta propia.");
			}
			if (!alreadyAccepted && answer.hidden()) {
				throw new ProblemException(ProblemType.CONFLICT, "La respuesta está oculta: no se acepta.");
			}
			Instant now = now();
			UUID accepted = post.toggleAccepted(answer.id());
			post.touch(now);
			posts.saveAndFlush(post);
			if (accepted != null) {
				events.publishEvent(new AnswerAccepted(user.organizationId(), post.cohortId(), post.id(), post.title(),
						answer.id(), answer.authorId(), user.accountId(), now));
			}
			return new AcceptDetails(accepted);
		});
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
