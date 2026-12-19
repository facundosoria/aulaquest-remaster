package com.aulaquest.platform.infrastructure.mail;

import com.aulaquest.platform.spi.mail.Mail;
import jakarta.mail.internet.AddressException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class SmtpMailSenderTest {

	private static final String ADDRESS = "alguien con espacios@aulaquest.test";

	@Test
	void si_el_correo_no_sale_el_log_no_guarda_la_direccion(CapturedOutput output) {
		SmtpMailSender sender = new SmtpMailSender(new RejectingSmtp(), new MailSettings("no-responder@aulaquest.test"));

		sender.send(new Mail(ADDRESS, "Tu código", "El código es 048213."));
		sender.finishPending();

		assertThat(output).contains("No se pudo mandar el correo \"Tu código\"", AddressException.class.getName())
				.doesNotContain("alguien con espacios").doesNotContain("048213");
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
