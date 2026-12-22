package com.aulaquest.platform.infrastructure.mail;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.Executor;

import com.aulaquest.platform.domain.MailOutboxEntry;
import com.aulaquest.platform.spi.mail.Mail;
import com.aulaquest.platform.spi.mail.MailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El único {@link MailSender}: deja el correo en la bandeja de salida ({@code platform_mail_outbox}) y vuelve.
 * Con una transacción abierta, el correo se guarda en ella y el envío se pide después del commit: si quien llama
 * deshace, el correo no existe y no sale. Sin transacción, guarda en una propia y pide el envío. Mandarlo es
 * trabajo de {@link MailDispatcher}, en otro hilo: quien llama no espera al servidor de correo ni se entera de si
 * falla.
 */
@Component
class OutboxMailSender implements MailSender {

	private static final Logger log = LoggerFactory.getLogger(OutboxMailSender.class);

	private final MailOutboxRepository outbox;
	private final MailDispatcher dispatcher;
	private final Executor executor;
	private final Clock clock;
	private final TransactionTemplate transaction;

	OutboxMailSender(MailOutboxRepository outbox, MailDispatcher dispatcher,
			@Qualifier(MailConfig.EXECUTOR) Executor executor, Clock clock, PlatformTransactionManager transactions) {
		this.outbox = outbox;
		this.dispatcher = dispatcher;
		this.executor = executor;
		this.clock = clock;
		// Por defecto se une a la transacción de quien llama, o abre una si no hay.
		this.transaction = new TransactionTemplate(transactions);
	}

	@Override
	public void send(Mail mail) {
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		transaction.executeWithoutResult(status -> {
			UUID id = outbox.save(new MailOutboxEntry(mail, now, now.plus(MailDispatcher.LIFETIME))).id();
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					requestDelivery(id);
				}
			});
		});
	}

	/** Nunca lanza: el correo ya está guardado y la tarea de reintentos lo toma si esto falla. */
	private void requestDelivery(UUID id) {
		try {
			executor.execute(() -> {
				try {
					dispatcher.dispatch(id);
				} catch (RuntimeException e) {
					log.error("No se pudo tomar el correo {} de la bandeja: {}", id, e.getClass().getName());
				}
			});
		} catch (RuntimeException e) {
			log.error("No se pudo pedir el envío del correo {}: {}", id, e.getClass().getName());
		}
	}
}
