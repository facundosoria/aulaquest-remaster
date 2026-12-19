package com.aulaquest.challenges.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.Difficulty;
import com.aulaquest.challenges.spi.CorrectionRelease;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

/** La configuración de un desafío congelada al publicarlo. No cambia nunca. Los intentos se corrigen con ella. */
@Entity
@Immutable
@Table(name = "challenges_version")
public class ChallengeVersion {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Column(nullable = false, updatable = false)
	private int number;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private Difficulty difficulty;

	@Column(nullable = false, updatable = false)
	private boolean mandatory;

	@Column(nullable = false, updatable = false)
	private int retries;

	@Column(name = "approval_threshold", nullable = false, updatable = false)
	private int approvalThreshold;

	@Column(name = "time_limit_minutes", updatable = false)
	private Integer timeLimitMinutes;

	@Column(name = "due_at", updatable = false)
	private Instant dueAt;

	@Column(updatable = false)
	private Integer coins;

	@Column(updatable = false)
	private Integer xp;

	@Enumerated(EnumType.STRING)
	@Column(name = "counted_attempt", nullable = false, updatable = false, length = 20)
	private CountedAttempt countedAttempt;

	@Enumerated(EnumType.STRING)
	@Column(name = "correction_release", nullable = false, updatable = false, length = 20)
	private CorrectionRelease correctionRelease;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ChallengeVersion() {
	}

	public ChallengeVersion(UUID challengeId, int number, ChallengeSettings settings, Instant now) {
		if (number < 1) {
			throw new IllegalArgumentException("Las versiones se numeran desde 1: " + number);
		}
		this.challengeId = Objects.requireNonNull(challengeId);
		this.number = number;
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
		this.createdAt = Objects.requireNonNull(now);
	}

	public ChallengeSettings settings() {
		return new ChallengeSettings(difficulty, mandatory, retries, approvalThreshold, timeLimitMinutes, dueAt, coins, xp,
				countedAttempt, correctionRelease);
	}

	public UUID id() {
		return id;
	}

	public UUID challengeId() {
		return challengeId;
	}

	public int number() {
		return number;
	}
}
