package com.aulaquest.economy.infrastructure;

import com.aulaquest.economy.application.AccountSweep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Todos los días a las 4:30 cierra las cuentas que un aviso perdido de {@code courses} dejó abiertas. Sin bloqueo
 * distribuido: el monolito corre en una sola instancia ({@code PLAN.md} §11 n.º 18 y 38).
 */
@Component
class AccountSweepJob {

	private static final Logger log = LoggerFactory.getLogger(AccountSweepJob.class);

	private final AccountSweep sweep;

	AccountSweepJob(AccountSweep sweep) {
		this.sweep = sweep;
	}

	@Scheduled(cron = "0 30 4 * * *")
	void closeLeftOpen() {
		int closed = sweep.sweep();
		if (closed > 0) {
			log.info("Repaso de cuentas: {} cerradas por un aviso perdido.", closed);
		}
	}
}
