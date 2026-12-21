package com.aulaquest.platform.infrastructure.mail;

import java.time.Clock;

import com.aulaquest.platform.spi.mail.Mail;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.testsupport.IntegrationTest;
import jakarta.mail.internet.AddressException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Era {@code SmtpMailSenderTest}: lo que comprobaba (el log no guarda la dirección ni el código cuando el servidor
 * rechaza el correo) sigue valiendo, ahora sobre el camino {@code OutboxMailSender} → {@code MailDispatcher} →
 * {@code SmtpMailTransport}. Pasó a {@code *IT} porque la bandeja necesita la base; el cuerpo del test es el mismo.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class SmtpMailSenderIT {

	private static final String ADDRESS = "alguien con espacios@aulaquest.test";

	private final MailOutboxRepository outbox;
	private final PlatformTransactionManager transactions;
	private final Clock clock;
	private final JdbcTemplate jdbc;

	@Autowired
	SmtpMailSenderIT(MailOutboxRepository outbox, PlatformTransactionManager transactions, Clock clock,
			JdbcTemplate jdbc) {
		this.outbox = outbox;
		this.transactions = transactions;
		this.clock = clock;
		this.jdbc = jdbc;
	}

	@Test
	void si_el_correo_no_sale_el_log_no_guarda_la_direccion(CapturedOutput output) {
		// El transporte SMTP de verdad (no existe como bean en los tests), con un servidor que rechaza todo, y el
		// envío inmediato en el mismo hilo.
		MailSettings settings = new MailSettings("no-responder@aulaquest.test");
		MailDispatcher dispatcher = new MailDispatcher(outbox, new SmtpMailTransport(new RejectingSmtp(), settings),
				clock, transactions);
		MailSender sender = new OutboxMailSender(outbox, dispatcher, Runnable::run, clock, transactions);
		try {
			sender.send(new Mail(ADDRESS, "Tu código", "El código es 048213."));

			assertThat(output).contains("No se pudo mandar el correo \"Tu código\"", AddressException.class.getName())
					.doesNotContain("alguien con espacios").doesNotContain("048213");
		} finally {
			// Quedó en la bandeja esperando el reintento: que la tarea de la corrida no lo mande a otro lado.
			jdbc.update("delete from platform_mail_outbox where recipient = ?", ADDRESS);
		}
	}

	/** Un servidor que rechaza la dirección y la repite en el error, como hace JavaMail. */
	private static final class RejectingSmtp extends JavaMailSenderImpl {

		@Override
		public void send(SimpleMailMessage message) {
			send(new SimpleMailMessage[] {message});
		}

		@Override
		public void send(SimpleMailMessage... messages) {
			AddressException cause = new AddressException("Illegal whitespace in address", ADDRESS);
			throw new MailSendException("Failed messages: " + cause + " in string ``" + ADDRESS + "''", cause);
		}
	}
}
