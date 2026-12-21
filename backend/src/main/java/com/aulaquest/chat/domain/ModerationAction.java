package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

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
 * El registro de lo que hizo un moderador: ocultar y restaurar un mensaje, resolver o descartar un reporte. Solo se
 * agrega. {@code reportId} es el reporte de las dos últimas; {@code reason} es el motivo de ocultar o las notas de
 * la resolución.
 */
@Entity(name = "ChatModerationAction")
@Table(name = "chat_moderation_action")
public class ModerationAction {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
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

	@Column(updatable = false, length = 500)
	private String reason;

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
		this.roomId = Objects.requireNonNull(roomId);
		this.messageId = Objects.requireNonNull(messageId);
		this.reportId = reportId;
		this.action = Objects.requireNonNull(action);
		this.reason = reason;
		this.actorId = Objects.requireNonNull(actorId);
		this.createdAt = Objects.requireNonNull(now);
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
