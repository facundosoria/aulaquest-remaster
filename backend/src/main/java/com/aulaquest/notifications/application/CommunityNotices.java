package com.aulaquest.notifications.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.spi.event.AnswerAccepted;
import com.aulaquest.community.spi.event.AnswerPosted;
import com.aulaquest.community.spi.event.CommentPosted;
import com.aulaquest.community.spi.event.ContentHidden;
import com.aulaquest.community.spi.event.ContentType;
import com.aulaquest.community.spi.event.ContentValidated;
import com.aulaquest.community.spi.event.ReportCreated;
import com.aulaquest.community.spi.event.ReportOutcome;
import com.aulaquest.community.spi.event.ReportResolved;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.StaffMember;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.notifications.domain.rules.ContentTarget;
import com.aulaquest.notifications.domain.rules.NotificationKind;
import com.aulaquest.notifications.domain.rules.NotificationTexts;
import com.aulaquest.notifications.domain.rules.NotificationTexts.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Los avisos que salen de {@code community}: una respuesta, un comentario, una respuesta aceptada, un contenido
 * validado u ocultado, un reporte nuevo (al personal de la cohorte) y un reporte resuelto (a quien reportó). Los
 * eventos traen el título de la publicación y los ids, así que acá no se le pregunta nada a {@code community}; solo
 * el aviso al personal pregunta a {@code courses} quién da la cohorte. Quien causó el hecho no se avisa a sí mismo:
 * lo resuelve {@link Inbox} con el {@code actorId} de cada pedido.
 */
@Service
public class CommunityNotices {

	private static final Logger log = LoggerFactory.getLogger(CommunityNotices.class);

	private final CohortMemberships memberships;
	private final CohortDirectory cohorts;
	private final FreshReads reads;
	private final Inbox inbox;

	public CommunityNotices(CohortMemberships memberships, CohortDirectory cohorts, FreshReads reads, Inbox inbox) {
		this.memberships = memberships;
		this.cohorts = cohorts;
		this.reads = reads;
		this.inbox = inbox;
	}

	/** Al autor de la publicación, salvo que la haya respondido él. */
	public int answerPosted(AnswerPosted event) {
		return post(NotificationKind.COMMUNITY_ANSWER, event.postAuthorId(), event.answerAuthorId(), event.answerId(),
				event.cohortId(), event.postId(), NotificationTexts.answerPosted(event.postTitle()));
	}

	/** Al autor de lo comentado (la publicación o una respuesta), salvo que lo haya comentado él. */
	public int commentPosted(CommentPosted event) {
		Optional<ContentTarget> target = target(event.targetType());
		if (target.isEmpty() || target.get() == ContentTarget.COMMENT) {
			log.info("Sin aviso de comentario: no se comenta un {} (comentario {})", event.targetType(),
					event.commentId());
			return 0;
		}
		return post(NotificationKind.COMMUNITY_COMMENT, event.targetAuthorId(), event.commentAuthorId(),
				event.commentId(), event.cohortId(), event.postId(),
				NotificationTexts.commentPosted(target.get(), event.postTitle()));
	}

	/** Al autor de la respuesta, salvo que la haya aceptado él (la acepta quien preguntó). */
	public int answerAccepted(AnswerAccepted event) {
		return post(NotificationKind.COMMUNITY_ANSWER_ACCEPTED, event.answerAuthorId(), event.acceptedBy(),
				event.answerId(), event.cohortId(), event.postId(), NotificationTexts.answerAccepted(event.postTitle()));
	}

	/** Al autor de lo validado: una publicación o una respuesta. */
	public int contentValidated(ContentValidated event) {
		Optional<ContentTarget> target = target(event.contentType());
		if (target.isEmpty() || target.get() == ContentTarget.COMMENT) {
			log.info("Sin aviso de validación: no se valida un {} (contenido {})", event.contentType(),
					event.contentId());
			return 0;
		}
		return post(NotificationKind.COMMUNITY_VALIDATED, event.authorId(), event.validatedBy(), event.contentId(),
				event.cohortId(), event.postId(),
				NotificationTexts.contentValidated(target.get(), event.postTitle()));
	}

	/** Al autor de lo oculto, con el motivo (cortado para que entre). */
	public int contentHidden(ContentHidden event) {
		Optional<ContentTarget> target = target(event.contentType());
		if (target.isEmpty()) {
			return 0;
		}
		return post(NotificationKind.COMMUNITY_HIDDEN, event.authorId(), event.hiddenBy(),
				event.moderationActionId(), event.cohortId(), event.postId(),
				NotificationTexts.contentHidden(target.get(), event.postTitle(), event.reason()));
	}

	/** A cada cuenta de la cohorte con papel de gestor o docente; el docente de solo lectura no recibe nada. */
	public int reportCreated(ReportCreated event) {
		List<UUID> staff = reads.read(() -> memberships.staff(event.cohortId()).stream()
				.filter(member -> member.role() == StaffRole.GESTOR || member.role() == StaffRole.PROFESSOR)
				.map(StaffMember::accountId).toList());
		Optional<CohortSummary> cohort = reads.read(() -> cohorts.find(event.cohortId()));
		if (cohort.isEmpty()) {
			log.info("Sin aviso de reporte: ya no existe la cohorte {}", event.cohortId());
			return 0;
		}
		Text text = NotificationTexts.reportCreated(cohort.get().name());
		return inbox.deliverAll(staff.stream()
				.map(account -> new NotificationDraft(NotificationKind.COMMUNITY_REPORT, account, event.reporterId(),
						event.reportId(), event.cohortId(), null, text))
				.toList());
	}

	/** A quien reportó, haya sido resuelto o descartado. */
	public int reportResolved(ReportResolved event) {
		return post(NotificationKind.COMMUNITY_REPORT_RESOLVED, event.reporterId(), event.resolvedBy(),
				event.reportId(), event.cohortId(), event.postId(),
				NotificationTexts.reportResolved(event.status() == ReportOutcome.DISMISSED, event.postTitle()));
	}

	private int post(NotificationKind kind, UUID recipient, UUID actor, UUID reference, UUID cohortId, UUID postId,
			Text text) {
		if (recipient == null) {
			log.info("Sin aviso {}: el hecho {} no tiene a quién avisar", kind, reference);
			return 0;
		}
		return inbox.deliver(new NotificationDraft(kind, recipient, actor, reference, cohortId, postId, text));
	}

	private static Optional<ContentTarget> target(ContentType type) {
		return Optional.ofNullable(type).map(value -> ContentTarget.valueOf(value.name()));
	}
}
