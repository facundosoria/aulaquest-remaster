package com.aulaquest.notifications.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.notifications.domain.rules.NotificationKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Un aviso de la campana de una cuenta. Texto plano; el título (hasta 120) y el cuerpo (hasta 500) los arma
 * {@code NotificationTexts} para que entren en la columna, y el enlace sale de {@code NotificationLinks}. Solo
 * {@code Inbox} escribe avisos nuevos.
 */
@Entity
@Table(name = "notifications_notification")
public class Notification {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "recipient_id", nullable = false, updatable = false)
	private UUID recipientId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = NotificationKind.MAX_NAME)
	private NotificationKind kind;

	@Column(name = "reference_id", nullable = false, updatable = false)
	private UUID referenceId;

	@Column(name = "cohort_id", updatable = false)
	private UUID cohortId;

	@Column(nullable = false, updatable = false, length = 120)
	private String title;

	@Column(nullable = false, updatable = false, length = 500)
	private String body;

	@Column(updatable = false, length = 300)
	private String link;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "read_at")
	private Instant readAt;

	protected Notification() {
	}

	/** Un aviso nuevo, sin leer. Los textos y el enlace llegan revisados por {@code Inbox}. */
	public Notification(UUID recipientId, NotificationKind kind, UUID referenceId, UUID cohortId, String title,
			String body, String link, Instant now) {
		this.recipientId = Objects.requireNonNull(recipientId);
		this.kind = Objects.requireNonNull(kind);
		this.referenceId = Objects.requireNonNull(referenceId);
		this.cohortId = cohortId;
		this.title = Objects.requireNonNull(title);
		this.body = Objects.requireNonNull(body);
		this.link = link;
		this.createdAt = Objects.requireNonNull(now);
	}

	/**
	 * Lo marca leído. Uno que ya estaba leído no cambia: conserva su hora de lectura.
	 *
	 * @return si cambió
	 */
	public boolean markRead(Instant now) {
		if (readAt != null) {
			return false;
		}
		readAt = Objects.requireNonNull(now);
		return true;
	}

	public UUID id() {
		return id;
	}

	public UUID recipientId() {
		return recipientId;
	}

	public NotificationKind kind() {
		return kind;
	}

	public UUID referenceId() {
		return referenceId;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public String title() {
		return title;
	}

	public String body() {
		return body;
	}

	public String link() {
		return link;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant readAt() {
		return readAt;
	}
}
