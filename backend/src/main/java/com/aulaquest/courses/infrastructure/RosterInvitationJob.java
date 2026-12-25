package com.aulaquest.courses.infrastructure;

import com.aulaquest.courses.application.RosterSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada cinco segundos manda lo que entra en el tope. No una vez por minuto: con un tope de minuto corrido, una vuelta
 * que llegara un instante antes de que se liberen los lugares perdería el minuto entero.
 */
@Component
class RosterInvitationJob {

	private static final Logger log = LoggerFactory.getLogger(RosterInvitationJob.class);

	private final RosterSender sender;

	RosterInvitationJob(RosterSender sender) {
		this.sender = sender;
	}

	@Scheduled(cron = "*/5 * * * * *")
	void send() {
		int sent = sender.sendBatch();
		if (sent > 0) {
			log.info("Invitaciones de la lista mandadas: {}.", sent);
		}
	}
}
