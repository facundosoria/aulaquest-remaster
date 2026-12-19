package com.aulaquest.testsupport;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.aulaquest.platform.spi.mail.Mail;
import com.aulaquest.platform.spi.mail.MailSender;

/**
 * Los correos que la aplicación mandó durante la corrida. Las organizaciones de prueba repiten los
 * emails, así que se mira siempre el último que recibió una dirección, o cuántos lleva.
 */
public class SentMails implements MailSender {

	private static final Pattern CODE = Pattern.compile("\\b(\\d{6})\\b");
	private static final Pattern LINK = Pattern.compile("(https?://\\S+)");

	private final List<Mail> sent = new CopyOnWriteArrayList<>();

	@Override
	public void send(Mail mail) {
		sent.add(mail);
	}

	public int countTo(String email) {
		return (int) sent.stream().filter(mail -> mail.to().equals(email)).count();
	}

	public Mail lastTo(String email) {
		return sent.reversed().stream().filter(mail -> mail.to().equals(email)).findFirst()
				.orElseThrow(() -> new AssertionError("No se mandó ningún correo a " + email));
	}

	/** El código de seis dígitos del último correo que recibió. */
	public String lastCodeTo(String email) {
		return find(CODE, lastTo(email));
	}

	/** El enlace del último correo que recibió. */
	public String lastLinkTo(String email) {
		return find(LINK, lastTo(email));
	}

	/** El token de ese enlace. */
	public String lastTokenTo(String email) {
		String link = lastLinkTo(email);
		return link.substring(link.indexOf("token=") + "token=".length());
	}

	private static String find(Pattern pattern, Mail mail) {
		Matcher matcher = pattern.matcher(mail.text());
		if (!matcher.find()) {
			throw new AssertionError("El correo \"" + mail.subject() + "\" no trae lo que se buscaba:\n" + mail.text());
		}
		return matcher.group(1);
	}
}
