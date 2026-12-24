package com.aulaquest.practical.infrastructure;

import java.time.Clock;

import com.aulaquest.practical.application.ReferenceRunSweep;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada minuto, el barrido de las pruebas de la solución. Sin bloqueo distribuido: el monolito corre en una sola
 * instancia ({@code PLAN.md} §11 n.º 18 y 38).
 */
@Component
class ReferenceRunJob {

	private final ReferenceRunSweep sweep;
	private final Clock clock;

	ReferenceRunJob(ReferenceRunSweep sweep, Clock clock) {
		this.sweep = sweep;
		this.clock = clock;
	}

	@Scheduled(cron = "30 * * * * *")
	void sweepReferenceRuns() {
		sweep.sweep(clock.instant());
	}
}
