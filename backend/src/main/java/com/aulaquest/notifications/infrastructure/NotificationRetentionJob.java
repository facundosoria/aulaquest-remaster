package com.aulaquest.notifications.infrastructure;

import java.time.Clock;

import com.aulaquest.notifications.application.NotificationRetention;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Todos los días a las 4:00 borra los avisos leídos hace más de 90 días, como el viejo
 * ({@code UserNotificationRetentionJob.java:68}). Sin bloqueo distribuido: el monolito corre en una sola
 * instancia ({@code PLAN.md} §11 n.º 18 y 38).
 */
@Component
class NotificationRetentionJob {

	static final String CRON = "0 0 4 * * *";

	private static final Logger log = LoggerFactory.getLogger(NotificationRetentionJob.class);

	private final NotificationRetention retention;
	private final Clock clock;

	NotificationRetentionJob(NotificationRetention retention, Clock clock) {
		this.retention = retention;
		this.clock = clock;
	}

	@Scheduled(cron = CRON)
	void purge() {
		int deleted = retention.purge(clock.instant());
		if (deleted > 0) {
			log.info("Retención de la campana: {} avisos leídos borrados.", deleted);
		}
	}
}
