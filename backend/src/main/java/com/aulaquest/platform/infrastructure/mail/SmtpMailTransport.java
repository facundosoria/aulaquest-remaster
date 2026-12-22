package com.aulaquest.platform.infrastructure.mail;

import com.aulaquest.platform.spi.mail.Mail;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Manda por SMTP, en el hilo de quien llama. En los tests no existe: ahí los correos quedan en memoria. */
@Component
@Profile("!test")
class SmtpMailTransport implements MailTransport {

	private final JavaMailSender smtp;
	private final MailSettings settings;

	SmtpMailTransport(JavaMailSender smtp, MailSettings settings) {
		this.smtp = smtp;
		this.settings = settings;
	}

	@Override
	public void deliver(Mail mail) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(settings.from());
		message.setTo(mail.to());
		message.setSubject(mail.subject());
		message.setText(mail.text());
		smtp.send(message);
	}
}
