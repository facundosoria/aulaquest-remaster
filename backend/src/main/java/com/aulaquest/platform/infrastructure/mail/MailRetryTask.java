package com.aulaquest.platform.infrastructure.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Toma los correos que no salieron (o que quedaron sin mandar porque la aplicación se cayó) cada 10 segundos, de a
 * 20. Sin ShedLock: la aplicación corre en una sola instancia ({@code PLAN.md} §11 n.º 18 y 38); aun así dos
 * pasadas no toman el mismo correo ({@link MailDispatcher}).
 */
@Component
class MailRetryTask {

	static final int BATCH = 20;

	private static final Logger log = LoggerFactory.getLogger(MailRetryTask.class);

	private final MailDispatcher dispatcher;

	MailRetryTask(MailDispatcher dispatcher) {
		this.dispatcher = dispatcher;
	}

	@Scheduled(fixedDelay = 10_000)
	void retry() {
		try {
			dispatcher.dispatchDue(BATCH);
		} catch (RuntimeException e) {
			log.error("La tarea de reintentos del correo falló: {}", e.getClass().getName());
		}
	}
}
