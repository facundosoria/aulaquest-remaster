package com.aulaquest.platform.infrastructure.mail;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.aulaquest.platform.spi.mail.Mail;
import com.aulaquest.platform.spi.mail.MailSender;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Manda por SMTP, cada correo en su propio hilo. Sin reintentos ni bandeja de salida: si el servidor
 * falla queda en el log y el usuario pide el correo de nuevo. Eso lo resuelve el módulo de
 * notificaciones cuando exista.
 *
 * <p>En los tests no existe: ahí los correos quedan en memoria.
 */
@Component
@Profile("!test")
class SmtpMailSender implements MailSender {

	private static final Logger log = LoggerFactory.getLogger(SmtpMailSender.class);

	private final JavaMailSender smtp;
	private final MailSettings settings;
	private final ExecutorService outbox = Executors.newVirtualThreadPerTaskExecutor();

	SmtpMailSender(JavaMailSender smtp, MailSettings settings) {
		this.smtp = smtp;
		this.settings = settings;
	}

	@Override
	public void send(Mail mail) {
		outbox.execute(() -> {
			SimpleMailMessage message = new SimpleMailMessage();
			message.setFrom(settings.from());
			message.setTo(mail.to());
			message.setSubject(mail.subject());
			message.setText(mail.text());
			try {
				smtp.send(message);
			} catch (RuntimeException e) {
				// Solo la clase del error: su mensaje y su traza pueden traer la dirección, y el log no
				// guarda direcciones ni códigos.
				log.error("No se pudo mandar el correo \"{}\": {}", mail.subject(),
						NestedExceptionUtils.getMostSpecificCause(e).getClass().getName());
			}
		});
	}

	@PreDestroy
	void finishPending() {
		outbox.close();
	}
}
