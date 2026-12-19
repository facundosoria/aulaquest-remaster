package com.aulaquest.challenges.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.Difficulty;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.CorrectionRelease;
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
 * Un desafío de una cohorte. Se edita solo en borrador ({@code PLAN.md} §11 n.º 135); publicarlo congela
 * la configuración en una {@link ChallengeVersion}. Borrador, publicado, archivado; o borrador, archivado
 * ({@code ec/shared/domain/enums/ChallengeStatus.java:28-30}). Nunca vuelve a borrador.
 */
@Entity
@Table(name = "challenges_challenge")
public class Challenge {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private ChallengeKind kind;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ChallengeStatus status;

	@Column(nullable = false, length = 100)
	private String title;

	private String description;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Difficulty difficulty;

	@Column(nullable = false)
	private boolean mandatory;

	@Column(nullable = false)
	private int retries;

	@Column(name = "approval_threshold", nullable = false)
	private int approvalThreshold;

	@Column(name = "time_limit_minutes")
	private Integer timeLimitMinutes;

	@Column(name = "due_at")
	private Instant dueAt;

	private Integer coins;

	private Integer xp;

	@Enumerated(EnumType.STRING)
	@Column(name = "counted_attempt", nullable = false, length = 20)
	private CountedAttempt countedAttempt;

	@Enumerated(EnumType.STRING)
	@Column(name = "correction_release", nullable = false, length = 20)
	private CorrectionRelease correctionRelease;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "published_at")
	private Instant publishedAt;

	@Column(name = "archived_at")
	private Instant archivedAt;

	protected Challenge() {
	}

	/** Un borrador. El título y la descripción ya vienen revisados ({@link ChallengeSettings#title}). */
	public Challenge(UUID cohortId, ChallengeKind kind, String title, String description, ChallengeSettings settings,
			UUID createdBy, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.kind = Objects.requireNonNull(kind);
		this.status = ChallengeStatus.DRAFT;
		this.title = Objects.requireNonNull(title);
		this.description = description;
		apply(settings);
		this.createdBy = Objects.requireNonNull(createdBy);
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/** Cambia el texto y la configuración. Solo en borrador: si no, 409 y nada cambia. */
	public void edit(String title, String description, ChallengeSettings settings, Instant now) {
		requireDraft("editar");
		this.title = Objects.requireNonNull(title);
		this.description = description;
		apply(settings);
		this.updatedAt = now;
	}

	/** Pasa a publicado. Solo desde borrador. */
	public void publish(Instant now) {
		requireDraft("publicar");
		status = ChallengeStatus.PUBLISHED;
		publishedAt = now;
		updatedAt = now;
	}

	/** Pasa a archivado, desde borrador o publicado. Archivar uno archivado es 409. */
	public void archive(Instant now) {
		if (status == ChallengeStatus.ARCHIVED) {
			throw new ProblemException(ProblemType.CONFLICT, "El desafío ya está archivado.");
		}
		status = ChallengeStatus.ARCHIVED;
		archivedAt = now;
		updatedAt = now;
	}

	public ChallengeSettings settings() {
		return new ChallengeSettings(difficulty, mandatory, retries, approvalThreshold, timeLimitMinutes, dueAt, coins, xp,
				countedAttempt, correctionRelease);
	}

	private void apply(ChallengeSettings settings) {
		this.difficulty = settings.difficulty();
		this.mandatory = settings.mandatory();
		this.retries = settings.retries();
		this.approvalThreshold = settings.approvalThreshold();
		this.timeLimitMinutes = settings.timeLimitMinutes();
		this.dueAt = settings.dueAt();
		this.coins = settings.coins();
		this.xp = settings.xp();
		this.countedAttempt = settings.countedAttempt();
		this.correctionRelease = settings.correctionRelease();
	}

	private void requireDraft(String action) {
		if (status != ChallengeStatus.DRAFT) {
			throw new ProblemException(ProblemType.CONFLICT, "Solo se puede " + action + " un desafío en borrador.");
		}
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public ChallengeKind kind() {
		return kind;
	}

	public ChallengeStatus status() {
		return status;
	}

	public String title() {
		return title;
	}

	public String description() {
		return description;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant publishedAt() {
		return publishedAt;
	}

	public Instant archivedAt() {
		return archivedAt;
	}
}
