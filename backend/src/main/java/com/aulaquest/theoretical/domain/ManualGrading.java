package com.aulaquest.theoretical.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Un intento que se entregó o venció con una abierta respondida y espera al docente: una fila por intento. La crea
 * {@code theoretical} en la transacción que deja el intento en corrección; {@code gradedAt} dice que el docente ya
 * puso los puntos y {@code doneAt}, que el intento ya se cerró.
 */
@Entity
@Table(name = "theoretical_grading")
public class ManualGrading {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "attempt_id", nullable = false, updatable = false)
	private UUID attemptId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Column(name = "submitted_at", nullable = false, updatable = false)
	private Instant submittedAt;

	@Column(name = "open_questions", nullable = false, updatable = false)
	private int openQuestions;

	@Column(name = "graded_by")
	private UUID gradedBy;

	@Column(name = "graded_at")
	private Instant gradedAt;

	@Column(name = "done_at")
	private Instant doneAt;

	protected ManualGrading() {
	}

	public ManualGrading(UUID attemptId, UUID cohortId, UUID challengeId, UUID studentId, int openQuestions,
			Instant submittedAt) {
		this.attemptId = Objects.requireNonNull(attemptId);
		this.cohortId = Objects.requireNonNull(cohortId);
		this.challengeId = Objects.requireNonNull(challengeId);
		this.studentId = Objects.requireNonNull(studentId);
		this.openQuestions = openQuestions;
		this.submittedAt = Objects.requireNonNull(submittedAt);
	}

	public boolean isGraded() {
		return gradedAt != null;
	}

	public UUID attemptId() {
		return attemptId;
	}

	public UUID challengeId() {
		return challengeId;
	}

	public UUID studentId() {
		return studentId;
	}

	public Instant submittedAt() {
		return submittedAt;
	}

	public int openQuestions() {
		return openQuestions;
	}

	/** El docente puso los puntos. Quien llama ya vio, con la fila bloqueada, que nadie lo había hecho. */
	public void grade(UUID by, Instant now) {
		if (isGraded()) {
			throw new IllegalStateException("El intento " + attemptId + " ya se corrigió");
		}
		this.gradedBy = Objects.requireNonNull(by);
		this.gradedAt = Objects.requireNonNull(now);
	}

	/** El intento se cerró. La primera hora queda. */
	public void done(Instant now) {
		if (doneAt == null) {
			doneAt = Objects.requireNonNull(now);
		}
	}
}
