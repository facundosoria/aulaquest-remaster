package com.aulaquest.practical.application;

import java.time.Clock;

import com.aulaquest.grading.spi.event.GradingFinished;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.rules.SourceRef.ReferenceKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * El aviso de que terminó un trabajo de una prueba de la solución ({@code ref:…}). Solo dice cuál mirar: lo que pasó se
 * lee de la base ({@link ReferenceRunProgress}). Nunca lanza: si falla o se pierde, el barrido llega igual.
 */
@Service
public class ReferenceRunListener {

	private static final Logger log = LoggerFactory.getLogger(ReferenceRunListener.class);

	private final ReferenceRunProgress progress;
	private final Clock clock;

	public ReferenceRunListener(ReferenceRunProgress progress, Clock clock) {
		this.progress = progress;
		this.clock = clock;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(GradingFinished event) {
		if (!ReferenceRunService.REQUESTER.equals(event.requester())) {
			return;
		}
		ReferenceKey.parse(event.requestKey()).ifPresent(key -> {
			try {
				TenantScope.run(event.organizationId(), () -> progress.advance(key.runId(), clock.instant()));
			}
			catch (RuntimeException e) {
				log.error("practical no pudo procesar {}; lo hace el barrido", event, e);
			}
		});
	}
}
