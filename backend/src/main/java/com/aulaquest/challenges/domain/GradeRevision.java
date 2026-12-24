package com.aulaquest.challenges.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeResultStatus;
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

/**
 * Un cambio de la nota de un intento, con quién, cuándo, por qué y qué había antes y después. Solo se agrega: la base
 * tampoco deja editarlo.
 */
@Entity(name = "ChallengeGradeRevision")
@Immutable
@Table(name = "challenges_grade_revision")
public class GradeRevision {

	/** El tipo de cambio. */
	public enum Kind {
		CORRECTION,
		ANNULMENT
	}

	/** La nota, el veredicto y la XP en un momento. */
	public record Mark(BigDecimal score, boolean passed, int xp) {
	}

	/** Lo que el cambio movió y dejó, para contestar lo mismo si se repite el pedido. */
	public record Effect(BigDecimal coinsMoved, BigDecimal coinsNotRecovered, int livesMoved,
			ChallengeResultStatus resultStatus, boolean otherPassedAttempt) {
	}

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "request_id", nullable = false, updatable = false)
	private UUID requestId;

	@Column(name = "attempt_id", nullable = false, updatable = false)
	private UUID attemptId;

	@Column(nullable = false, updatable = false)
	private int number;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private Kind kind;

	@Column(nullable = false, updatable = false, length = 500)
	private String reason;

	@Column(name = "score_before", nullable = false, updatable = false, precision = 5, scale = 2)
	private BigDecimal scoreBefore;

	@Column(name = "score_after", nullable = false, updatable = false, precision = 5, scale = 2)
	private BigDecimal scoreAfter;

	@Column(name = "passed_before", nullable = false, updatable = false)
	private boolean passedBefore;

	@Column(name = "passed_after", nullable = false, updatable = false)
	private boolean passedAfter;

	@Column(name = "xp_before", nullable = false, updatable = false)
	private int xpBefore;

	@Column(name = "xp_after", nullable = false, updatable = false)
	private int xpAfter;

	@Column(name = "coins_moved", nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal coinsMoved;

	@Column(name = "coins_not_recovered", nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal coinsNotRecovered;

	@Column(name = "lives_moved", nullable = false, updatable = false)
	private int livesMoved;

	@Enumerated(EnumType.STRING)
	@Column(name = "result_status", nullable = false, updatable = false, length = 20)
	private ChallengeResultStatus resultStatus;

	@Column(name = "other_passed_attempt", nullable = false, updatable = false)
	private boolean otherPassedAttempt;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected GradeRevision() {
	}

	public GradeRevision(UUID requestId, UUID attemptId, int number, Kind kind, String reason, Mark before, Mark after,
			Effect effect, UUID createdBy, Instant createdAt) {
		this.requestId = requestId;
		this.attemptId = attemptId;
		this.number = number;
		this.kind = kind;
		this.reason = reason;
		this.scoreBefore = before.score();
		this.passedBefore = before.passed();
		this.xpBefore = before.xp();
		this.scoreAfter = after.score();
		this.passedAfter = after.passed();
		this.xpAfter = after.xp();
		this.coinsMoved = effect.coinsMoved();
		this.coinsNotRecovered = effect.coinsNotRecovered();
		this.livesMoved = effect.livesMoved();
		this.resultStatus = effect.resultStatus();
		this.otherPassedAttempt = effect.otherPassedAttempt();
		this.createdBy = createdBy;
		this.createdAt = createdAt;
	}

	/**
	 * Si es el pedido que la creó: el mismo intento, partiendo de la misma revisión, con la misma nota y motivo. Una
	 * anulación no trae nota.
	 */
	public boolean sameRequest(UUID attempt, Kind askedKind, int expectedRevision, BigDecimal score, String askedReason) {
		return attemptId.equals(attempt) && kind == askedKind && number == expectedRevision + 1
				&& (askedKind == Kind.ANNULMENT || scoreAfter.compareTo(score) == 0) && reason.equals(askedReason);
	}

	public Kind kind() {
		return kind;
	}

	public String reason() {
		return reason;
	}

	public UUID createdBy() {
		return createdBy;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public UUID attemptId() {
		return attemptId;
	}

	public int number() {
		return number;
	}

	public Mark before() {
		return new Mark(scoreBefore, passedBefore, xpBefore);
	}

	public Mark after() {
		return new Mark(scoreAfter, passedAfter, xpAfter);
	}

	public Effect effect() {
		return new Effect(coinsMoved, coinsNotRecovered, livesMoved, resultStatus, otherPassedAttempt);
	}
}
