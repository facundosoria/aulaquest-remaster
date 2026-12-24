package com.aulaquest.notifications.infrastructure;

import com.aulaquest.identity.spi.event.TermsPublished;
import com.aulaquest.notifications.application.TermsNotices;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Escucha la publicación de términos de {@code identity}, después del commit. */
@Component
class TermsEvents {

	private final TermsNotices notices;

	TermsEvents(TermsNotices notices) {
		this.notices = notices;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(TermsPublished event) {
		EventScope.run(event.organizationId(), "TermsPublished version=" + event.version(),
				() -> notices.termsPublished(event));
	}
}
