package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.chat.domain.rules.MessageText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Un mensaje de una sala. Su texto no cambia nunca (no se edita ni lo borra su autor, como el viejo); lo único que
 * cambia es si un moderador lo ocultó. El texto llega ya revisado por {@link MessageText}; acá se vuelve a
 * comprobar el largo, porque es lo que la columna guarda.
 */
@Entity(name = "ChatMessage")
@Table(name = "chat_message")
public class Message {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "room_id", nullable = false, updatable = false)
	private UUID roomId;

	@Column(nullable = false, updatable = false)
	private long seq;

	@Column(name = "author_id", nullable = false, updatable = false)
	private UUID authorId;

	@Column(nullable = false, updatable = false, length = MessageText.MAX_LENGTH)
	private String body;

	@Column(name = "client_message_id", updatable = false, length = 80)
	private String clientMessageId;

	@Column(nullable = false)
	private boolean hidden;

	@Column(name = "sent_at", nullable = false, updatable = false)
	private Instant sentAt;

	protected Message() {
	}

	public Message(UUID roomId, long seq, UUID authorId, String body, String clientMessageId, Instant sentAt) {
		if (seq < 1) {
			throw new IllegalArgumentException("El número de un mensaje empieza en 1");
		}
		Objects.requireNonNull(body);
		if (body.isEmpty() || body.codePointCount(0, body.length()) > MessageText.MAX_LENGTH) {
			throw new IllegalArgumentException("El texto de un mensaje va de 1 a " + MessageText.MAX_LENGTH + " caracteres");
		}
		this.roomId = Objects.requireNonNull(roomId);
		this.seq = seq;
		this.authorId = Objects.requireNonNull(authorId);
		this.body = body;
		this.clientMessageId = clientMessageId;
		this.hidden = false;
		this.sentAt = Objects.requireNonNull(sentAt);
	}

	/** Lo oculta. Devuelve si cambió algo: ocultar uno oculto no cambia nada. */
	public boolean hide() {
		boolean changed = !hidden;
		hidden = true;
		return changed;
	}

	/** Lo restaura. Devuelve si cambió algo. */
	public boolean restore() {
		boolean changed = hidden;
		hidden = false;
		return changed;
	}

	/** Si lo mandó esa cuenta. */
	public boolean isBy(UUID account) {
		return authorId.equals(account);
	}

	public UUID id() {
		return id;
	}

	public UUID roomId() {
		return roomId;
	}

	public long seq() {
		return seq;
	}

	public UUID authorId() {
		return authorId;
	}

	public String body() {
		return body;
	}

	public String clientMessageId() {
		return clientMessageId;
	}

	public boolean hidden() {
		return hidden;
	}

	public Instant sentAt() {
		return sentAt;
	}
}
