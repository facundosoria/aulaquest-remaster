package com.aulaquest.testsupport;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.aulaquest.platform.infrastructure.mail.MailTransport;
import com.aulaquest.platform.spi.mail.Mail;
import org.springframework.mail.MailSendException;

/**
 * El transporte de correo de los tests: ningún correo sale, quedan acá los que el servidor "aceptó". Las
 * organizaciones de prueba repiten los emails, así que se mira siempre el último que recibió una dirección, o
 * cuántos lleva.
 *
 * <p>Se puede programar por dirección, para probar la bandeja de salida: que falle los próximos n intentos
 * ({@link #failNext}) o que haga algo antes de aceptar el correo ({@link #beforeDelivery}), por ejemplo esperar.
 * Cada test usa su propia dirección y lo deshace al terminar ({@link #reset}).
 */
public class SentMails implements MailTransport {

	private static final Pattern CODE = Pattern.compile("\\b(\\d{6})\\b");
	private static final Pattern LINK = Pattern.compile("(https?://\\S+)");

	private final List<Mail> sent = new CopyOnWriteArrayList<>();
	private final Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();
	private final Map<String, AtomicInteger> attempts = new ConcurrentHashMap<>();
	private final Map<String, Consumer<Mail>> hooks = new ConcurrentHashMap<>();

	@Override
	public void deliver(Mail mail) {
		attempts.computeIfAbsent(mail.to(), key -> new AtomicInteger()).incrementAndGet();
		Consumer<Mail> hook = hooks.get(mail.to());
		if (hook != null) {
			hook.accept(mail);
		}
		AtomicInteger pending = failures.get(mail.to());
		if (pending != null && pending.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
			// Como JavaMail: el mensaje del error repite la dirección.
			throw new MailSendException("Failed messages: invalid address <" + mail.to() + "> in string ``"
					+ mail.to() + "''");
		}
		sent.add(mail);
	}

	/** Que los próximos {@code times} intentos de mandar a esa dirección fallen. */
	public void failNext(String email, int times) {
		failures.put(email, new AtomicInteger(times));
	}

	/** Que cada intento de mandar a esa dirección corra esto antes de ser aceptado o de fallar. */
	public void beforeDelivery(String email, Consumer<Mail> hook) {
		hooks.put(email, hook);
	}

	/** Deshace lo programado para esa dirección. */
	public void reset(String email) {
		failures.remove(email);
		hooks.remove(email);
	}

	/** Cuántas veces se intentó mandar a esa dirección, haya salido o no. */
	public int attemptsTo(String email) {
		AtomicInteger count = attempts.get(email);
		return count == null ? 0 : count.get();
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
