package com.aulaquest.challenges.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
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
import org.hibernate.annotations.TenantId;

/**
 * Cómo le va a un alumno en un desafío: una fila por alumno y desafío, desde su primer intento. Es
 * también el cerrojo de todo lo que hace ese alumno en ese desafío (abrir, entregar, vencer).
 */
@Entity(name = "ChallengeResult")
@Table(name = "challenges_result")
public class Result {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ChallengeResultStatus status;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "counted_attempt_id")
	private UUID countedAttemptId;

	@Column(name = "counted_score", precision = 5, scale = 2)
	private BigDecimal countedScore;

	@Column(name = "first_passed_at")
	private Instant firstPassedAt;

	@Column(name = "last_attempt_at", nullable = false)
	private Instant lastAttemptAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Result() {
	}

	/** El resultado de quien abre su primer intento: en curso. */
	public Result(UUID challengeId, UUID cohortId, UUID studentId, Instant now) {
		this.challengeId = Objects.requireNonNull(challengeId);
		this.cohortId = Objects.requireNonNull(cohortId);
		this.studentId = Objects.requireNonNull(studentId);
		this.status = ChallengeResultStatus.IN_PROGRESS;
		this.attempts = 1;
		this.lastAttemptAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/** Abrió un intento y con él lleva {@code used} usados. */
	public void opened(int used, Instant now) {
		attempts = Math.max(attempts, used);
		lastAttemptAt = now;
		updatedAt = now;
	}

	/**
	 * Lo que dejó un intento cerrado. Aprobar no se deshace: {@code firstPassedAt} queda con la primera.
	 *
	 * @param countedAttemptId el intento que da la nota, o {@code null}
	 */
	public void settle(ChallengeResultStatus status, UUID countedAttemptId, BigDecimal countedScore, boolean passedNow,
			Instant now) {
		if (this.status == ChallengeResultStatus.PASSED && status != ChallengeResultStatus.PASSED) {
			throw new IllegalStateException("Un resultado aprobado no vuelve atrás");
		}
		this.status = Objects.requireNonNull(status);
		this.countedAttemptId = countedAttemptId;
		this.countedScore = countedScore;
		if (passedNow && firstPassedAt == null) {
			firstPassedAt = now;
		}
		this.updatedAt = now;
	}

	/**
	 * Lo que queda después de corregir una nota: acá un aprobado sí puede dejar de estarlo, y con él la fecha. Si sigue
	 * aprobado conserva la que tenía, salvo que todos los intentos hoy aprobados se hayan cerrado después.
	 *
	 * @param earliestPass cuándo se cerró el primero de los que hoy están aprobados; {@code null} si no hay o si la fecha
	 *            no se toca
	 */
	public void correct(ChallengeResultStatus status, UUID countedAttemptId, BigDecimal countedScore,
			Instant earliestPass, Instant now) {
		if (status != ChallengeResultStatus.PASSED) {
			firstPassedAt = null;
		} else if (firstPassedAt == null) {
			firstPassedAt = now;
		} else if (earliestPass != null && earliestPass.isAfter(firstPassedAt)) {
			firstPassedAt = earliestPass;
		}
		this.status = Objects.requireNonNull(status);
		this.countedAttemptId = countedAttemptId;
		this.countedScore = countedScore;
		this.updatedAt = now;
	}

	/** Anularon un intento: le quedan {@code used} usados. */
	public void annulled(int used, Instant now) {
		attempts = used;
		updatedAt = now;
	}

	public boolean hasPassed() {
		return firstPassedAt != null;
	}

	public UUID id() {
		return id;
	}

	public UUID challengeId() {
		return challengeId;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID studentId() {
		return studentId;
	}

	public ChallengeResultStatus status() {
		return status;
	}

	public int attempts() {
		return attempts;
	}

	public UUID countedAttemptId() {
		return countedAttemptId;
	}

	public BigDecimal countedScore() {
		return countedScore;
	}

	public Instant firstPassedAt() {
		return firstPassedAt;
	}

	public Instant lastAttemptAt() {
		return lastAttemptAt;
	}
}
