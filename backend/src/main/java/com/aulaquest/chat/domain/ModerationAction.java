package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableActions;
import com.aulaquest.chat.domain.port.UnreadableMessages.Reason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.TenantId;
import org.springframework.data.domain.Persistable;

/**
 * El registro de lo que hizo un moderador: ocultar y restaurar un mensaje, resolver o descartar un reporte. Solo se
 * agrega. {@code reportId} es el reporte de las dos últimas; {@code reason} es el motivo de ocultar o las notas de
 * la resolución.
 */
@Entity(name = "ChatModerationAction")
@Table(name = "chat_moderation_action")
@EntityListeners({ActionSealing.class, ActionOpening.class})
public class ModerationAction implements Persistable<UUID> {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "room_id", nullable = false, updatable = false)
	private UUID roomId;

	@Column(name = "message_id", nullable = false, updatable = false)
	private UUID messageId;

	@Column(name = "report_id", updatable = false)
	private UUID reportId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private ModerationKind action;

	/** Solo lo que una base de desarrollo guardó antes del cifrado. */
	@Column(name = "reason", insertable = false, updatable = false, length = 500)
	private String plainReason;

	@Column(name = "reason_sealed", updatable = false, length = 2_740)
	private String sealedReason;

	/** El texto: el que se escribió o, al cargar, el descifrado ({@link ActionOpening}). */
	@Transient
	private String reason;

	@Transient
	private boolean stored;

	@Column(name = "actor_id", nullable = false, updatable = false)
	private UUID actorId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ModerationAction() {
	}

	public ModerationAction(UUID roomId, UUID messageId, UUID reportId, ModerationKind action, String reason,
			UUID actorId, Instant now) {
		boolean aboutReport = action == ModerationKind.RESOLVE_REPORT || action == ModerationKind.DISMISS_REPORT;
		if (aboutReport != (reportId != null)) {
			throw new IllegalArgumentException("Resolver o descartar lleva el reporte; ocultar y restaurar, no");
		}
		this.id = UUID.randomUUID();
		this.roomId = Objects.requireNonNull(roomId);
		this.messageId = Objects.requireNonNull(messageId);
		this.reportId = reportId;
		this.action = Objects.requireNonNull(action);
		this.reason = reason;
		this.actorId = Objects.requireNonNull(actorId);
		this.createdAt = Objects.requireNonNull(now);
	}

	void sealWith(MessageSeal seal, UUID organization) {
		sealedReason = reason == null ? null : seal.seal(reason, context(organization));
		stored = true;
	}

	/** Descifra lo cargado. Lo que no se puede leer queda como {@link Message#UNAVAILABLE} y se avisa. */
	void openWith(MessageSeal seal, UnreadableActions report) {
		stored = true;
		if (sealedReason == null) {
			reason = plainReason;
			if (plainReason != null && !seal.readsPlaintext()) {
				report.addAction(id, Reason.PLAINTEXT, null);
				reason = Message.UNAVAILABLE;
			}
			return;
		}
		reason = seal.open(sealedReason, context(organizationId)).orElseGet(() -> {
			String missing = seal.missingKey(sealedReason).orElse(null);
			report.addAction(id, missing != null ? Reason.MISSING_KEY : Reason.NOT_AUTHENTIC, missing);
			return Message.UNAVAILABLE;
		});
	}

	/** Organización, fila, mensaje, quién moderó y qué hizo: con otro de cualquiera, el motivo no se abre. */
	private String context(UUID organization) {
		return "chat_moderation_action.reason|" + organization + "|" + id + "|" + messageId + "|" + actorId + "|"
				+ action;
	}

	@Override
	public UUID getId() {
		return id;
	}

	@Override
	public boolean isNew() {
		return !stored;
	}

	public UUID id() {
		return id;
	}

	public UUID roomId() {
		return roomId;
	}

	public UUID messageId() {
		return messageId;
	}

	public UUID reportId() {
		return reportId;
	}

	public ModerationKind action() {
		return action;
	}

	public String reason() {
		return reason;
	}

	public UUID actorId() {
		return actorId;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
