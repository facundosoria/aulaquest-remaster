package com.aulaquest.platform.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.mail.Mail;
import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Un correo en la bandeja de salida: guardado hasta que el servidor de correo lo acepta o vence. Se borra en el
 * acto al salir y, si no salió, a los 15 minutos de creado, después de su último intento: lo que más dura de su
 * contenido (el enlace para cambiar la clave) vence a los 15 minutos.
 */
@Entity
@GlobalEntity("Un correo en tránsito de cualquier módulo: no es un dato de una organización y se borra al salir.")
@Table(name = "platform_mail_outbox")
public class MailOutboxEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false, updatable = false, length = Mail.MAX_TO)
	private String recipient;

	@Column(nullable = false, updatable = false, length = Mail.MAX_SUBJECT)
	private String subject;

	@Column(nullable = false, updatable = false, columnDefinition = "text")
	private String body;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "next_attempt_at", nullable = false)
	private Instant nextAttemptAt;

	protected MailOutboxEntry() {
	}

	/** Un correo nuevo: listo para salir ya, sin intentos. */
	public MailOutboxEntry(Mail mail, Instant now, Instant expiresAt) {
		this.recipient = mail.to();
		this.subject = mail.subject();
		this.body = mail.text();
		this.createdAt = now;
		this.expiresAt = expiresAt;
		this.attempts = 0;
		this.nextAttemptAt = now;
	}

	/**
	 * Lo toma quien lo va a mandar: cuenta el intento y no lo deja tomar a otro hasta que pase {@code hold}. Si
	 * quien lo tomó se cae antes de terminar, el correo vuelve a estar disponible pasada la reserva.
	 */
	public void reserve(Instant now, Duration hold) {
		attempts++;
		nextAttemptAt = now.plus(hold);
	}

	/**
	 * El servidor falló a las {@code now}: el próximo intento va a {@code now + wait}, pero nunca después del
	 * vencimiento. Si ese intento caería después, se lo adelanta al vencimiento: es el último.
	 *
	 * @return si queda un intento; {@code false} si el que falló ya era el último (era la hora del vencimiento o más)
	 */
	public boolean retryAfter(Instant now, Duration wait) {
		if (!now.isBefore(expiresAt)) {
			return false;
		}
		Instant next = now.plus(wait);
		nextAttemptAt = next.isAfter(expiresAt) ? expiresAt : next;
		return true;
	}

	/**
	 * Si al tomarlo a las {@code now} todavía se lo manda: antes del vencimiento, sí. Después, solo si es su último
	 * intento (agendado justo al vencimiento) y se lo toma con menos de {@code grace} de demora. Si no, ya venció: la
	 * aplicación estuvo parada y su contenido no sirve.
	 */
	public boolean sendableAt(Instant now, Duration grace) {
		if (now.isBefore(expiresAt)) {
			return true;
		}
		return nextAttemptAt.equals(expiresAt) && !now.isAfter(expiresAt.plus(grace));
	}

	public UUID id() {
		return id;
	}

	public Mail mail() {
		return new Mail(recipient, subject, body);
	}

	public int attempts() {
		return attempts;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant expiresAt() {
		return expiresAt;
	}

	public Instant nextAttemptAt() {
		return nextAttemptAt;
	}
}
