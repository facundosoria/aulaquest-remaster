package com.aulaquest.community.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.community.application.ModerationDetails.ActionEntry;
import com.aulaquest.community.application.ModerationDetails.ActionResult;
import com.aulaquest.community.application.ModerationDetails.ValidationResult;
import com.aulaquest.community.application.ThreadDetails.AuthorDetails;
import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.CommunityStanding;
import com.aulaquest.community.domain.ModerationAction;
import com.aulaquest.community.domain.ModerationKind;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.TargetType;
import com.aulaquest.community.domain.port.Answers;
import com.aulaquest.community.domain.port.Comments;
import com.aulaquest.community.domain.port.ModerationActions;
import com.aulaquest.community.domain.port.Posts;
import com.aulaquest.community.domain.rules.ContentLimits;
import com.aulaquest.community.spi.event.ContentHidden;
import com.aulaquest.community.spi.event.ContentType;
import com.aulaquest.community.spi.event.ContentValidated;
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
 * La moderación del personal: ocultar y restaurar una publicación, una respuesta o un comentario; cerrar, reabrir,
 * bloquear y desbloquear una publicación; dar y quitar el sello docente a una publicación o una respuesta; y leer el
 * registro de todo eso. Cada acción que cambia algo deja una línea en el registro, en la misma transacción.
 *
 * <p>Reglas del viejo, copiadas enteras: ocultar lo oculto o restaurar lo visible es 409
 * ({@code ContentHiddenStateService.java:214-218}, {@code :243-247}, {@code :272-276}); lo borrado y los comentarios de
 * una respuesta borrada son 404 ({@code :134-143}); cerrar pide una abierta, reabrir una cerrada, bloquear una abierta
 * o cerrada y desbloquear una bloqueada, que vuelve al estado de antes ({@code PostStatusStateService.java:140-156});
 * en una cohorte archivada nada se modera, 409 ({@code :155}); ocultar, cerrar y bloquear piden motivo y las
 * acciones que lo deshacen no ({@code ModerationActionApplier.java:95-96}); el sello se da sin más, y darlo a lo que ya
 * lo tiene no hace nada ({@code TeacherValidationService.java:110-116}). Esas dos cosas no cambian: el foro archivado
 * <em>no</em> frena a quien modera (el viejo no lo miraba) y una publicación bloqueada tampoco.
 *
 * <p>Se toma lo moderado para actualizar y, si cuelga de una publicación, la publicación para compartir ({@link
 * ContentLocks}): dos que ocultan lo mismo a la vez se ordenan, uno lo oculta y el otro recibe 409 con una sola línea
 * en el registro y un solo evento. La hora y la pregunta a {@code courses} van después de los bloqueos.
 */
@Service
public class ModerationService {

	private final Posts posts;
	private final Answers answers;
	private final Comments comments;
	private final ModerationActions actions;
	private final ContentLocks locks;
	private final CommunityAccess access;
	private final ThreadViews views;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	public ModerationService(Posts posts, Answers answers, Comments comments, ModerationActions actions,
			ContentLocks locks, CommunityAccess access, ThreadViews views, ApplicationEventPublisher events,
			PlatformTransactionManager transactions, Clock clock) {
		this.posts = posts;
		this.answers = answers;
		this.comments = comments;
		this.actions = actions;
		this.locks = locks;
		this.access = access;
		this.views = views;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/**
	 * Oculta, restaura, cierra, reabre, bloquea o desbloquea. {@code HIDE}, {@code CLOSE} y {@code LOCK} piden motivo
	 * (1 a 500); las otras lo aceptan.
	 */
	public ActionResult moderate(AuthenticatedUser user, TargetType type, UUID targetId, ModerationKind action,
			String rawReason) {
		String reason = reason(type, action, rawReason);
		return transaction.execute(status -> {
			Target target = lock(type, targetId);
			Instant now = authorize(user, target);
			switch (action) {
				case HIDE -> {
					switch (type) {
						case POST -> target.post.hide(now);
						case ANSWER -> target.answer.hide(now);
						case COMMENT -> target.comment.hide(now);
					}
				}
				case RESTORE -> {
					switch (type) {
						case POST -> target.post.restore(now);
						case ANSWER -> target.answer.restore(now);
						case COMMENT -> target.comment.restore(now);
					}
				}
				case CLOSE -> target.post.close(now);
				case REOPEN -> target.post.reopen(now);
				case LOCK -> target.post.lock(now);
				case UNLOCK -> target.post.unlock(now);
				default -> throw new IllegalStateException(action.name());
			}
			save(type, target);
			ModerationAction line = record(user, target, type, targetId, action, reason, now);
			boolean hidden = hidden(type, target);
			if (action == ModerationKind.HIDE) {
				events.publishEvent(new ContentHidden(user.organizationId(), target.post.cohortId(), target.post.id(),
						target.post.title(), line.id(), ContentType.valueOf(type.name()), targetId, authorOf(type, target),
						reason, user.accountId(), now));
			}
			return new ActionResult(type, targetId, action, hidden, type == TargetType.POST ? target.post.status() : null,
					line.id());
		});
	}

	/**
	 * Da o quita el sello docente a una publicación o una respuesta. Pedir lo que ya está así devuelve 200 sin
	 * cambiar nada: ni otra línea en el registro ni otro evento. El evento solo sale al dar el sello.
	 */
	public ValidationResult validate(AuthenticatedUser user, TargetType type, UUID targetId, boolean validated) {
		if (type == TargetType.COMMENT) {
			throw new IllegalArgumentException("Un comentario no se valida.");
		}
		return transaction.execute(status -> {
			Target target = lock(type, targetId);
			Instant now = authorize(user, target);
			boolean changed = type == TargetType.POST ? target.post.setValidated(validated)
					: target.answer.setValidated(validated);
			if (changed) {
				save(type, target);
				record(user, target, type, targetId, validated ? ModerationKind.VALIDATE : ModerationKind.UNVALIDATE, null,
						now);
				if (validated) {
					events.publishEvent(new ContentValidated(user.organizationId(), target.post.cohortId(),
							target.post.id(), target.post.title(), ContentType.valueOf(type.name()), targetId,
							authorOf(type, target), user.accountId(), now));
				}
			}
			return new ValidationResult(type, targetId, type == TargetType.POST ? target.post.validated()
					: target.answer.validated());
		});
	}

	/** El registro de moderación de la cohorte, lo último primero: lo ve quien modera y el docente de solo lectura. */
	public Page<ActionEntry> actions(AuthenticatedUser user, UUID cohortId, int page, int size) {
		Pageable pageable = Pages.request(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
		return readOnly.execute(status -> {
			CommunityAccess.Resolved resolved = access.resolve(cohortId, user);
			if (!resolved.standing().canViewModeration()) {
				throw CommunityAccess.forbidden();
			}
			Page<ModerationAction> found = actions.findByCohortId(cohortId, pageable);
			Map<UUID, AuthorDetails> people = views.authors(found.getContent().stream().map(ModerationAction::actorId)
					.toList());
			List<ActionEntry> entries = found.getContent().stream()
					.map(line -> new ActionEntry(line.id(), line.postId(), line.targetType(), line.targetId(), line.action(),
							line.reason(), people.get(line.actorId()), line.createdAt()))
					.toList();
			return new PageImpl<>(entries, pageable, found.getTotalElements());
		});
	}

	/** Los bloqueos de lo moderado y de lo que lo contiene, en el orden de {@link ContentLocks}. */
	private Target lock(TargetType type, UUID targetId) {
		ContentLocks.Locked locked = switch (type) {
			case POST -> locks.post(targetId);
			case ANSWER -> locks.answer(targetId, false);
			case COMMENT -> locks.comment(targetId);
		};
		return new Target(locked.post(), locked.answer(), locked.comment());
	}

	/**
	 * Quién es, qué ve (lo borrado no existe: 404), que modera (403) y que la cohorte no está archivada (409), todo
	 * con lo bloqueado ya releído; devuelve la hora, que se toma recién ahora.
	 */
	private Instant authorize(AuthenticatedUser user, Target target) {
		CommunityAccess.Resolved resolved = access.resolveForWrite(target.post.cohortId(), user);
		CommunityStanding standing = resolved.standing();
		ThreadGuards.requireCanPost(standing);
		ThreadGuards.requireVisible(standing, user.accountId(), target.post);
		if (target.answer != null) {
			ThreadGuards.requireVisible(standing, user.accountId(), target.answer);
		}
		if (target.comment != null) {
			ThreadGuards.requireVisible(standing, user.accountId(), target.comment);
		}
		if (!standing.canModerate()) {
			throw CommunityAccess.forbidden();
		}
		CommunityAccess.requireWritable(standing);
		return now();
	}

	private ModerationAction record(AuthenticatedUser user, Target target, TargetType type, UUID targetId,
			ModerationKind action, String reason, Instant now) {
		return actions.saveAndFlush(new ModerationAction(target.post.cohortId(), target.post.id(), type, targetId, action,
				reason, user.accountId(), now));
	}

	private void save(TargetType type, Target target) {
		switch (type) {
			case POST -> posts.saveAndFlush(target.post);
			case ANSWER -> answers.saveAndFlush(target.answer);
			case COMMENT -> comments.saveAndFlush(target.comment);
		}
	}

	private static boolean hidden(TargetType type, Target target) {
		return switch (type) {
			case POST -> target.post.hidden();
			case ANSWER -> target.answer.hidden();
			case COMMENT -> target.comment.hidden();
		};
	}

	private static UUID authorOf(TargetType type, Target target) {
		return switch (type) {
			case POST -> target.post.authorId();
			case ANSWER -> target.answer.authorId();
			case COMMENT -> target.comment.authorId();
		};
	}

	/** Valida lo que entra antes de abrir la transacción: qué acción es de qué cosa y el motivo. */
	private static String reason(TargetType type, ModerationKind action, String rawReason) {
		if (action == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta la acción.");
		}
		switch (action) {
			case HIDE -> {
				return ContentLimits.requiredReason(rawReason);
			}
			case RESTORE -> {
				return ContentLimits.optionalReason(rawReason);
			}
			case CLOSE, LOCK -> {
				requirePost(type, action);
				return ContentLimits.requiredReason(rawReason);
			}
			case REOPEN, UNLOCK -> {
				requirePost(type, action);
				return ContentLimits.optionalReason(rawReason);
			}
			default -> throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El sello docente se da en /validation, no en /moderation.");
		}
	}

	private static void requirePost(TargetType type, ModerationKind action) {
		if (type != TargetType.POST) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					action + " es solo de publicaciones.");
		}
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	/** Lo moderado y lo que lo contiene; lo que no entra es {@code null}. */
	private record Target(Post post, Answer answer, Comment comment) {
	}
}
