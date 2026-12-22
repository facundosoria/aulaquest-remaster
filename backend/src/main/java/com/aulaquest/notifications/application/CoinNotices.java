package com.aulaquest.notifications.application;

import java.util.Map;
import java.util.Optional;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.economy.spi.event.CoinsMoved;
import com.aulaquest.notifications.domain.rules.NotificationKind;
import com.aulaquest.notifications.domain.rules.NotificationTexts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * El aviso de un ajuste manual de monedas: dado, quitado o anulado. Una compra o el premio de un desafío no avisan
 * (el alumno ve la compra en su respuesta y el premio ya viaja con el intento corregido); un tipo de asiento que no
 * figura acá tampoco, así uno nuevo de {@code economy} no llega a la campana sin que alguien lo decida.
 */
@Service
public class CoinNotices {

	private static final Logger log = LoggerFactory.getLogger(CoinNotices.class);

	/** Los tipos de asiento de {@code economy} que avisan, y qué aviso dan. */
	private static final Map<String, NotificationKind> KINDS = Map.of(
			"MANUAL_GRANT_CREDIT", NotificationKind.COINS_GRANTED,
			"MANUAL_GRANT_DEBIT", NotificationKind.COINS_REMOVED,
			"REVERSAL", NotificationKind.COINS_GRANT_VOIDED);

	private final CohortDirectory cohorts;
	private final FreshReads reads;
	private final Inbox inbox;

	public CoinNotices(CohortDirectory cohorts, FreshReads reads, Inbox inbox) {
		this.cohorts = cohorts;
		this.reads = reads;
		this.inbox = inbox;
	}

	/** @return cuántos avisos creó (0 o 1) */
	public int moved(CoinsMoved event) {
		NotificationKind kind = event.type() == null ? null : KINDS.get(event.type());
		if (kind == null) {
			return 0;
		}
		Optional<CohortSummary> cohort = reads.read(() -> cohorts.find(event.cohortId()));
		if (cohort.isEmpty()) {
			log.info("Sin aviso de monedas: ya no existe la cohorte {}", event.cohortId());
			return 0;
		}
		return inbox.deliver(new NotificationDraft(kind, event.studentId(), event.actorId(), event.entryId(),
				event.cohortId(), null, NotificationTexts.coins(kind, event.amount(), cohort.get().name())));
	}
}
