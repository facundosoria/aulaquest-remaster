package com.aulaquest.notifications.infrastructure;

import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.challenges.spi.event.AttemptGraded;
import com.aulaquest.challenges.spi.event.ChallengePublished;
import com.aulaquest.notifications.application.ChallengeNotices;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Escucha a {@code challenges} después del commit. Si el pedido se deshace, no llega nada. */
@Component
class ChallengeEvents {

	private final ChallengeNotices notices;

	ChallengeEvents(ChallengeNotices notices) {
		this.notices = notices;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(ChallengePublished event) {
		EventScope.run(event.organizationId(), "ChallengePublished challenge=" + event.challengeId() + " cohort="
				+ event.cohortId(), () -> notices.published(event));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(AttemptGraded event) {
		EventScope.run(event.organizationId(), "AttemptGraded attempt=" + event.attemptId() + " cohort="
				+ event.cohortId(), () -> notices.graded(event));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(AttemptCorrected event) {
		EventScope.run(event.organizationId(), "AttemptCorrected attempt=" + event.attemptId() + " revision="
				+ event.revisionId(), () -> notices.corrected(event));
	}
}
