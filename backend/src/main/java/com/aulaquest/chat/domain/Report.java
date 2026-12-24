package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableMessages.Reason;
import com.aulaquest.chat.domain.port.UnreadableTexts;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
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
 * El reporte de un mensaje de la sala de una cohorte. Nace pendiente; un moderador lo resuelve o lo descarta, con
 * notas, y ahí queda. El motivo, el comentario y las notas llegan revisados por {@code ChatLimits}.
 */
@Entity(name = "ChatReport")
@Table(name = "chat_report")
@EntityListeners(ReportSealing.class)
public class Report implements Persistable<UUID> {

	// El id se pone al crear: es parte de lo que ata cada valor cifrado a su fila.
	@Id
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

	/** Solo lo que una base de desarrollo guardó antes del cifrado; igual las notas. */
	@Column(name = "comment", updatable = false, length = 500)
	private String plainComment;

	@Column(name = "comment_sealed", updatable = false, length = 2_740)
	private String sealedComment;

	@Transient
	private String comment;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private ReportStatus status;

	@Column(name = "resolution_notes", updatable = false, length = 500)
	private String plainNotes;

	@Column(name = "resolution_notes_sealed", length = 2_740)
	private String sealedNotes;

	@Transient
	private String resolutionNotes;

	/** Si {@link #close} dejó notas que todavía no se cifraron. */
	@Transient
	private boolean notesToSeal;

	@Transient
	private boolean stored;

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
		this.id = UUID.randomUUID();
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
		this.notesToSeal = true;
		this.resolvedBy = Objects.requireNonNull(actor);
		this.resolvedAt = Objects.requireNonNull(now);
	}

	/** La organización no está todavía en la entity. */
	void sealComment(MessageSeal seal, UUID organization) {
		sealedComment = comment == null ? null : seal.seal(comment, context("comment", organization));
		stored = true;
	}

	void sealNotes(MessageSeal seal) {
		if (notesToSeal) {
			sealedNotes = seal.seal(resolutionNotes, notesContext());
			notesToSeal = false;
		}
	}

	/** Descifra lo cargado. Lo que no se puede leer queda como {@link Message#UNAVAILABLE} y se avisa. */
	void openWith(MessageSeal seal, UnreadableTexts report) {
		stored = true;
		notesToSeal = false;
		comment = open(seal, report, "comment", sealedComment, plainComment, context("comment", organizationId));
		resolutionNotes = open(seal, report, "resolution_notes", sealedNotes, plainNotes, notesContext());
	}

	private String open(MessageSeal seal, UnreadableTexts report, String column, String sealed, String plaintext,
			String context) {
		if (sealed == null && plaintext == null) {
			return null;
		}
		if (sealed == null && seal.readsPlaintext()) {
			return plaintext;
		}
		if (sealed == null) {
			report.add(id, column, Reason.PLAINTEXT, null);
			return Message.UNAVAILABLE;
		}
		return seal.open(sealed, context).orElseGet(() -> {
			String missing = seal.missingKey(sealed).orElse(null);
			report.add(id, column, missing != null ? Reason.MISSING_KEY : Reason.NOT_AUTHENTIC, missing);
			return Message.UNAVAILABLE;
		});
	}

	/** Organización, columna, fila, mensaje y quién reportó: con otro de cualquiera, el valor no se abre. */
	private String context(String column, UUID organization) {
		return "chat_report." + column + "|" + organization + "|" + id + "|" + messageId + "|" + reporterId;
	}

	/** Las notas se cifran en la actualización que guarda quién resolvió, así que además llevan esa cuenta. */
	private String notesContext() {
		return context("resolution_notes", organizationId) + "|" + resolvedBy;
	}

	@Override
	public UUID getId() {
		return id;
	}

	@Override
	public boolean isNew() {
		return !stored;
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
