package com.aulaquest.community.domain;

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
 * Un reporte de una publicación, respuesta o comentario. Nace pendiente; un moderador lo resuelve o lo descarta
 * con notas, una sola vez. Un miembro no tiene dos pendientes sobre lo mismo (único parcial en la base,
 * {@link #PENDING_CONSTRAINT}).
 */
@Entity(name = "CommunityReport")
@Table(name = "community_report")
public class Report {

	/** El único parcial: un reporte pendiente por miembro y por cosa. */
	public static final String PENDING_CONSTRAINT = "community_report_pending_key";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "post_id", nullable = false, updatable = false)
	private UUID postId;

	@Enumerated(EnumType.STRING)
	@Column(name = "target_type", nullable = false, updatable = false, length = 10)
	private TargetType targetType;

	@Column(name = "target_id", nullable = false, updatable = false)
	private UUID targetId;

	@Column(name = "reporter_id", nullable = false, updatable = false)
	private UUID reporterId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private ReportReason reason;

	@Column(updatable = false, length = 500)
	private String description;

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

	/** Un reporte pendiente. Con {@code OTHER} la descripción es obligatoria; la revisa quien llama. */
	public Report(UUID cohortId, UUID postId, TargetType targetType, UUID targetId, UUID reporterId,
			ReportReason reason, String description, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.postId = Objects.requireNonNull(postId);
		this.targetType = Objects.requireNonNull(targetType);
		this.targetId = Objects.requireNonNull(targetId);
		this.reporterId = Objects.requireNonNull(reporterId);
		this.reason = Objects.requireNonNull(reason);
		this.description = description;
		this.status = ReportStatus.PENDING;
		this.createdAt = Objects.requireNonNull(now);
	}

	/**
	 * Lo resuelve o lo descarta.
	 *
	 * @throws ProblemException 409 si ya estaba resuelto o descartado; 400 si el estado pedido es pendiente
	 */
	public void resolve(ReportStatus outcome, String notes, UUID moderator, Instant now) {
		if (outcome == ReportStatus.PENDING) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Un reporte se resuelve o se descarta.");
		}
		if (status != ReportStatus.PENDING) {
			throw new ProblemException(ProblemType.CONFLICT, "El reporte ya estaba resuelto.");
		}
		this.status = outcome;
		this.resolutionNotes = Objects.requireNonNull(notes);
		this.resolvedBy = Objects.requireNonNull(moderator);
		this.resolvedAt = Objects.requireNonNull(now);
	}

	public boolean isPending() {
		return status == ReportStatus.PENDING;
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID postId() {
		return postId;
	}

	public TargetType targetType() {
		return targetType;
	}

	public UUID targetId() {
		return targetId;
	}

	public UUID reporterId() {
		return reporterId;
	}

	public ReportReason reason() {
		return reason;
	}

	public String description() {
		return description;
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
