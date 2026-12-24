package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableMessages;
import com.aulaquest.chat.domain.port.UnreadableMessages.Reason;
import com.aulaquest.chat.domain.rules.MessageText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.TenantId;
import org.springframework.data.domain.Persistable;

/**
 * Un mensaje de una sala. Su texto no cambia nunca (no se edita ni lo borra su autor, como el viejo); lo único que
 * cambia es si un moderador lo ocultó. El texto llega ya revisado por {@link MessageText}; acá se vuelve a
 * comprobar el largo, porque es lo que la columna guarda.
 */
@Entity(name = "ChatMessage")
@Table(name = "chat_message")
@EntityListeners(MessageSealing.class)
public class Message implements Persistable<UUID> {

	/** Lo que se lee en lugar del texto de un mensaje que no se puede descifrar. */
	public static final String UNAVAILABLE = "[mensaje no disponible]";

	// El id se pone al crear y no al insertar: es parte de lo que ata el valor cifrado a su fila.
	@Id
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

	/** Solo lo que una base de desarrollo guardó antes del cifrado; en lo nuevo es nulo. */
	@Column(name = "body", updatable = false, length = MessageText.MAX_LENGTH)
	private String plaintext;

	@Column(name = "body_sealed", updatable = false, length = 10_740)
	private String sealedBody;

	/** El texto, ya descifrado. No se guarda así. */
	@Transient
	private String body;

	@Transient
	private boolean unreadable;

	@Transient
	private boolean stored;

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
		this.id = UUID.randomUUID();
		this.roomId = Objects.requireNonNull(roomId);
		this.seq = seq;
		this.authorId = Objects.requireNonNull(authorId);
		this.body = body;
		this.clientMessageId = clientMessageId;
		this.hidden = false;
		this.sentAt = Objects.requireNonNull(sentAt);
	}

	/** Deja el valor a guardar. La organización no está todavía en la entity. */
	void sealWith(MessageSeal seal, UUID organization) {
		sealedBody = seal.seal(body, context(organization));
		plaintext = null;
		stored = true;
	}

	/** Descifra lo cargado. Si no se puede, el texto queda como {@link #UNAVAILABLE} y se avisa por qué. */
	void openWith(MessageSeal seal, UnreadableMessages report) {
		stored = true;
		Optional<String> text = sealedBody != null ? seal.open(sealedBody, context(organizationId))
				: Optional.ofNullable(plaintext).filter(old -> seal.readsPlaintext());
		unreadable = text.isEmpty();
		body = text.orElse(UNAVAILABLE);
		if (unreadable) {
			String missing = sealedBody == null ? null : seal.missingKey(sealedBody).orElse(null);
			report.add(id, sealedBody == null ? Reason.PLAINTEXT
					: missing != null ? Reason.MISSING_KEY : Reason.NOT_AUTHENTIC, missing);
		}
	}

	/** Lo que no cambia nunca y dice de qué fila es: con otro de cualquiera de estos, el valor no se abre. */
	private String context(UUID organization) {
		return "chat_message|" + organization + "|" + roomId + "|" + id + "|" + seq + "|" + authorId;
	}

	/** Si ese es su texto. De uno que no se puede leer no se sabe: {@code false}. */
	public boolean says(String text) {
		return !unreadable && body.equals(text);
	}

	@Override
	public UUID getId() {
		return id;
	}

	@Override
	public boolean isNew() {
		return !stored;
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
