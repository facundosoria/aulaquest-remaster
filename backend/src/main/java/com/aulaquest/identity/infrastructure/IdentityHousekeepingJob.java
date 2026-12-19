package com.aulaquest.identity.infrastructure;

import java.time.Clock;

import com.aulaquest.identity.application.IdentityHousekeeping;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Corre la purga una vez por día, de madrugada. */
@Component
class IdentityHousekeepingJob {

	private static final Logger log = LoggerFactory.getLogger(IdentityHousekeepingJob.class);

	private final IdentityHousekeeping housekeeping;
	private final Clock clock;

	IdentityHousekeepingJob(IdentityHousekeeping housekeeping, Clock clock) {
		this.housekeeping = housekeeping;
		this.clock = clock;
	}

	@Scheduled(cron = "0 30 3 * * *")
	void purge() {
		log.info("Purga de identity: {} filas vencidas borradas.", housekeeping.purge(clock.instant()));
	}
}
