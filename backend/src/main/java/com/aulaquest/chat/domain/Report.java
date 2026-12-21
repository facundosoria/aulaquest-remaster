package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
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
 * El reporte de un mensaje de la sala de una cohorte. Nace pendiente; un moderador lo resuelve o lo descarta, con
 * notas, y ahí queda. El motivo, el comentario y las notas llegan revisados por {@code ChatLimits}.
 */
@Entity(name = "ChatReport")
@Table(name = "chat_report")
public class Report {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "room_id", nullable = false, updatable = false)
	private UUID roomId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "message_id", nullable = false, updatable = false)
	private UUID messageId;

	@Column(name = "reporter_id", nullable = false, updatable = false)
	private UUID reporterId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private ReportReason reason;

	@Column(updatable = false, length = 500)
	private String comment;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private ReportStatus status;

	@Column(name = "resolution_notes", length = 500)
	private String resolutionNotes;

	@Column(name = "resolved_by")
	private UUID resolvedBy;

	@Column(name = "resolved_at")
	private Instant resolvedAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Report() {
	}

	/** @param comment obligatorio con {@link ReportReason#OTHER}, opcional en los demás */
	public Report(UUID roomId, UUID cohortId, UUID messageId, UUID reporterId, ReportReason reason, String comment,
			Instant now) {
		if (Objects.requireNonNull(reason) == ReportReason.OTHER && (comment == null || comment.isBlank())) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Con el motivo OTHER hay que escribir un comentario.");
		}
		this.roomId = Objects.requireNonNull(roomId);
		this.cohortId = Objects.requireNonNull(cohortId);
		this.messageId = Objects.requireNonNull(messageId);
		this.reporterId = Objects.requireNonNull(reporterId);
		this.reason = reason;
		this.comment = comment;
		this.status = ReportStatus.PENDING;
		this.createdAt = Objects.requireNonNull(now);
	}

	/**
	 * Lo resuelve ({@link ReportStatus#RESOLVED}) o lo descarta ({@link ReportStatus#DISMISSED}). Uno que ya no está
	 * pendiente es 409: se llama con el reporte bloqueado y releído.
	 */
	public void close(ReportStatus outcome, String notes, UUID actor, Instant now) {
		if (outcome == ReportStatus.PENDING) {
			throw new IllegalArgumentException("Un reporte se cierra resuelto o descartado");
		}
		if (status != ReportStatus.PENDING) {
			throw new ProblemException(ProblemType.CONFLICT, "El reporte ya está " + (status == ReportStatus.RESOLVED
					? "resuelto" : "descartado") + ".");
		}
		this.status = outcome;
		this.resolutionNotes = Objects.requireNonNull(notes);
		this.resolvedBy = Objects.requireNonNull(actor);
		this.resolvedAt = Objects.requireNonNull(now);
	}

	public boolean isPending() {
		return status == ReportStatus.PENDING;
	}

	public UUID id() {
		return id;
	}

	public UUID roomId() {
		return roomId;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID messageId() {
		return messageId;
	}

	public UUID reporterId() {
		return reporterId;
	}

	public ReportReason reason() {
		return reason;
	}

	public String comment() {
		return comment;
	}

	public ReportStatus status() {
		return status;
	}

	public String resolutionNotes() {
		return resolutionNotes;
	}

	public UUID resolvedBy() {
		return resolvedBy;
	}

	public Instant resolvedAt() {
		return resolvedAt;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
