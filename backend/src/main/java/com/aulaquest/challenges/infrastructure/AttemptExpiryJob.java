package com.aulaquest.challenges.infrastructure;

import java.time.Clock;

import com.aulaquest.challenges.application.AttemptExpirySweep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada minuto, en el segundo 0, cierra los intentos vencidos de todas las organizaciones. Sin bloqueo
 * distribuido: el monolito corre en una sola instancia ({@code PLAN.md} §11 n.º 18 y 38).
 */
@Component
class AttemptExpiryJob {

	private static final Logger log = LoggerFactory.getLogger(AttemptExpiryJob.class);

	private final AttemptExpirySweep sweep;
	private final Clock clock;

	AttemptExpiryJob(AttemptExpirySweep sweep, Clock clock) {
		this.sweep = sweep;
		this.clock = clock;
	}

	@Scheduled(cron = "0 * * * * *")
	void closeExpired() {
		int closed = sweep.closeExpired(clock.instant());
		if (closed > 0) {
			log.info("Intentos vencidos cerrados: {}.", closed);
		}
	}
}
