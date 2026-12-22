package com.aulaquest.notifications.infrastructure;

import com.aulaquest.community.spi.event.AnswerAccepted;
import com.aulaquest.community.spi.event.AnswerPosted;
import com.aulaquest.community.spi.event.CommentPosted;
import com.aulaquest.community.spi.event.ContentHidden;
import com.aulaquest.community.spi.event.ContentValidated;
import com.aulaquest.community.spi.event.ReportCreated;
import com.aulaquest.community.spi.event.ReportResolved;
import com.aulaquest.notifications.application.CommunityNotices;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Escucha a {@code community} después del commit. Al log va el tipo de evento y sus ids, nunca el título ni el
 * motivo: son texto de un usuario.
 */
@Component
class CommunityEvents {

	private final CommunityNotices notices;

	CommunityEvents(CommunityNotices notices) {
		this.notices = notices;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(AnswerPosted event) {
		EventScope.run(event.organizationId(), "AnswerPosted answer=" + event.answerId() + " post=" + event.postId(),
				() -> notices.answerPosted(event));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(CommentPosted event) {
		EventScope.run(event.organizationId(), "CommentPosted comment=" + event.commentId() + " post=" + event.postId(),
				() -> notices.commentPosted(event));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(AnswerAccepted event) {
		EventScope.run(event.organizationId(), "AnswerAccepted answer=" + event.answerId() + " post=" + event.postId(),
				() -> notices.answerAccepted(event));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(ContentValidated event) {
		EventScope.run(event.organizationId(), "ContentValidated content=" + event.contentId() + " post="
				+ event.postId(), () -> notices.contentValidated(event));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(ContentHidden event) {
		EventScope.run(event.organizationId(), "ContentHidden action=" + event.moderationActionId() + " post="
				+ event.postId(), () -> notices.contentHidden(event));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(ReportCreated event) {
		EventScope.run(event.organizationId(), "ReportCreated report=" + event.reportId() + " cohort="
				+ event.cohortId(), () -> notices.reportCreated(event));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(ReportResolved event) {
		EventScope.run(event.organizationId(), "ReportResolved report=" + event.reportId() + " cohort="
				+ event.cohortId(), () -> notices.reportResolved(event));
	}
}
