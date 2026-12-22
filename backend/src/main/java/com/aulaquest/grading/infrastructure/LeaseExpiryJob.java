package com.aulaquest.grading.infrastructure;

import java.time.Clock;

import com.aulaquest.grading.application.LeaseExpirySweep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada minuto, en el segundo 30, vence los leases pasados de toda la instalación. Sin bloqueo distribuido: el
 * monolito corre en una sola instancia ({@code PLAN.md} §11 n.º 18 y 38).
 */
@Component
class LeaseExpiryJob {

	private static final Logger log = LoggerFactory.getLogger(LeaseExpiryJob.class);

	private final LeaseExpirySweep sweep;
	private final Clock clock;

	LeaseExpiryJob(LeaseExpirySweep sweep, Clock clock) {
		this.sweep = sweep;
		this.clock = clock;
	}

	@Scheduled(cron = "30 * * * * *")
	void expireLeases() {
		int expired = sweep.expire(clock.instant());
		if (expired > 0) {
			log.info("Leases de corrección vencidos: {}.", expired);
		}
	}
}
