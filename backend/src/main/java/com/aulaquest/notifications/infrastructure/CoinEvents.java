package com.aulaquest.notifications.infrastructure;

import com.aulaquest.economy.spi.event.CoinsMoved;
import com.aulaquest.notifications.application.CoinNotices;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Escucha a {@code economy} después del commit. */
@Component
class CoinEvents {

	private final CoinNotices notices;

	CoinEvents(CoinNotices notices) {
		this.notices = notices;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(CoinsMoved event) {
		EventScope.run(event.organizationId(), "CoinsMoved entry=" + event.entryId() + " cohort=" + event.cohortId(),
				() -> notices.moved(event));
	}
}
