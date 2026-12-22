package com.aulaquest.practical.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.practical.domain.rules.GitNames;
import com.aulaquest.practical.domain.rules.Score;
import com.aulaquest.practical.domain.rules.SourceRef;
import com.aulaquest.practical.domain.rules.SourceRef.RequestKey;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/**
 * Una entrega de un intento: el commit entregado, el trabajo de {@code grading} que la corrige y, al final, la nota.
 * Nace en cola (o con 0, si no se entregó nada) y se cierra una sola vez, con nota o fallida. Se cambia con la fila
 * bloqueada.
 */
@Entity
@Table(name = "practical_submission")
public class Submission {

	/** El motivo de la entrega con 0 de un espacio que nunca se abrió. */
	public static final String NOTHING_DELIVERED = "NOTHING_DELIVERED";
	/** Una sola entrega en cola por intento. */
	public static final String QUEUED_CONSTRAINT = "practical_submission_queued_key";
	/** Un número de entrega por intento. */
	public static final String NUMBER_CONSTRAINT = "practical_submission_number_key";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "attempt_id", nullable = false, updatable = false)
	private UUID attemptId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Column(nullable = false, updatable = false)
	private int number;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "commit_sha", updatable = false, length = 40)
	private String commitSha;

	@Column(name = "request_key", length = 100)
	private String requestKey;

	@Column(name = "job_count", nullable = false)
	private int jobCount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private SubmissionStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "requested_by", nullable = false, updatable = false, length = 20)
	private ClosedBy requestedBy;

	@Column(precision = 5, scale = 2)
	private BigDecimal score;

	@Enumerated(EnumType.STRING)
	@Column(length = 20)
	private Outcome outcome;

	@Column(length = 100)
	private String reason;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "suite_points")
	private String suitePoints;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "graded_at")
	private Instant gradedAt;

	protected Submission() {
	}

	private Submission(UUID attemptId, UUID challengeId, UUID studentId, int number, ClosedBy requestedBy, Instant now) {
		this.attemptId = Objects.requireNonNull(attemptId);
		this.challengeId = Objects.requireNonNull(challengeId);
		this.studentId = Objects.requireNonNull(studentId);
		this.number = number;
		this.requestedBy = Objects.requireNonNull(requestedBy);
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/** La entrega de un commit, en cola con su primer trabajo. */
	public static Submission queued(UUID attemptId, UUID challengeId, UUID studentId, int number, String commitSha,
			ClosedBy requestedBy, Instant now) {
		if (!GitNames.isCommitSha(commitSha)) {
			throw new IllegalArgumentException("Un commit son 40 hexadecimales en minúscula.");
		}
		Submission submission = new Submission(attemptId, challengeId, studentId, number, requestedBy, now);
		submission.commitSha = commitSha;
		submission.status = SubmissionStatus.QUEUED;
		submission.jobCount = 1;
		// La clave revisa que el número vaya de 1 a 5.
		submission.requestKey = new RequestKey(attemptId, number, 1).format();
		return submission;
	}

	/** La de un espacio que nunca se abrió: nota 0 sin encolar. */
	public static Submission nothingDelivered(UUID attemptId, UUID challengeId, UUID studentId, int number,
			ClosedBy requestedBy, Instant now) {
		if (number < 1 || number > SourceRef.MAX_SUBMISSIONS) {
			throw new IllegalArgumentException("El número de una entrega va de 1 a 5.");
		}
		Submission submission = new Submission(attemptId, challengeId, studentId, number, requestedBy, now);
		submission.status = SubmissionStatus.GRADED;
		submission.score = BigDecimal.ZERO.setScale(Score.SCALE);
		submission.reason = NOTHING_DELIVERED;
		submission.suitePoints = SuitePointsJson.write(List.of());
		submission.gradedAt = now;
		return submission;
	}

	/** El trabajo falló por la infraestructura: pasa al siguiente, hasta 3 por entrega. */
	public RequestKey nextJob(Instant now) {
		require("reencolar");
		RequestKey next = new RequestKey(attemptId, number, jobCount).nextJob();
		this.jobCount = next.job();
		this.requestKey = next.format();
		this.updatedAt = Objects.requireNonNull(now);
		return next;
	}

	/** Cierra la entrega con su nota. */
	public void grade(Score.Graded graded, Outcome outcome, String reason, Instant now) {
		require("calificar");
		this.status = SubmissionStatus.GRADED;
		this.score = graded.score();
		this.suitePoints = SuitePointsJson.write(graded.suites());
		this.outcome = Objects.requireNonNull(outcome);
		this.reason = reason;
		this.gradedAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/** Cierra la entrega sin nota. */
	public void fail(Instant now) {
		require("dar por fallida");
		this.status = SubmissionStatus.FAILED;
		this.updatedAt = Objects.requireNonNull(now);
	}

	public boolean canRetry() {
		return status == SubmissionStatus.QUEUED && jobCount < SourceRef.MAX_JOBS;
	}

	private void require(String action) {
		if (status != SubmissionStatus.QUEUED) {
			throw new IllegalStateException("No se puede " + action + " la entrega " + id + " en " + status + ".");
		}
	}

	public UUID id() {
		return id;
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

	public int number() {
		return number;
	}

	public String commitSha() {
		return commitSha;
	}

	public String requestKey() {
		return requestKey;
	}

	public int jobCount() {
		return jobCount;
	}

	public SubmissionStatus status() {
		return status;
	}

	public ClosedBy requestedBy() {
		return requestedBy;
	}

	public BigDecimal score() {
		return score;
	}

	public Outcome outcome() {
		return outcome;
	}

	public String reason() {
		return reason;
	}

	public List<Score.SuitePoints> suitePoints() {
		return SuitePointsJson.read(suitePoints);
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}

	public Instant gradedAt() {
		return gradedAt;
	}
}
