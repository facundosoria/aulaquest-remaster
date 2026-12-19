package com.aulaquest.reporting.infrastructure;

import com.aulaquest.reporting.application.AlertEvaluator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Evalúa las alertas de todas las organizaciones cada 15 minutos, en punto, como el sistema viejo
 * ({@code AlertEvaluatorServiceImpl.scheduledEvaluation}, {@code 0 *}{@code /15 * * * *}). Sin bloqueo
 * distribuido: el monolito corre en una sola instancia.
 */
@Component
class AlertEvaluationJob {

	private static final Logger log = LoggerFactory.getLogger(AlertEvaluationJob.class);

	private final AlertEvaluator evaluator;

	AlertEvaluationJob(AlertEvaluator evaluator) {
		this.evaluator = evaluator;
	}

	@Scheduled(cron = "0 */15 * * * *")
	void evaluate() {
		int changed = evaluator.evaluateAll();
		if (changed > 0) {
			log.info("Evaluación de alertas: {} abiertas, actualizadas o cerradas.", changed);
		}
	}
}
