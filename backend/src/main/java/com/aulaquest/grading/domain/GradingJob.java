package com.aulaquest.grading.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.grading.domain.rules.RequestLimits.CheckedRequest;
import com.aulaquest.grading.domain.rules.ResultLimits.CheckedResult;
import com.aulaquest.grading.domain.rules.ResultLimits.CheckedSuite;
import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
 * Un pedido de corrección de una organización y, al terminar, su resultado crudo. Termina una sola vez: {@code DONE}
 * con el resultado del worker o con el motivo con el que lo rechazó el monolito, o {@code INFRA_FAILED}; después no
 * cambia más (spec de {@code grading}, "Trabajo").
 *
 * <p>{@code attempts} es cuántas veces lo tomó un worker: 1 la primera, 2 la que sigue a un lease vencido.
 */
@Entity
@Table(name = "grading_job")
public class GradingJob {

	/** El único de la clave del pedido, por nombre: encolar lo atrapa a él y a nada más. */
	public static final String REQUEST_KEY_CONSTRAINT = "grading_job_request_key";
	/** El motivo con el que el monolito cierra un trabajo cuyo archivo pasa los 10 MiB. */
	public static final String SOURCE_TOO_LARGE = "SOURCE_TOO_LARGE";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false, updatable = false, length = 30)
	private String requester;

	@Column(name = "request_key", nullable = false, updatable = false, length = 100)
	private String requestKey;

	@Column(name = "request_hash", nullable = false, updatable = false, length = 64)
	private String requestHash;

	@Column(name = "student_id", updatable = false)
	private UUID studentId;

	@Convert(converter = ProfileConverter.class)
	@Column(nullable = false, updatable = false, length = 40)
	private GradingProfile profile;

	@Column(name = "timeout_seconds", nullable = false, updatable = false)
	private int timeoutSeconds;

	@Column(name = "memory_mb", nullable = false, updatable = false)
	private int memoryMb;

	@Column(name = "source_ref", nullable = false, updatable = false, length = 500)
	private String sourceRef;

	@Column(name = "tests_ref", nullable = false, updatable = false, length = 500)
	private String testsRef;

	@Column(name = "run_plan", nullable = false, updatable = false, columnDefinition = "text")
	private String runPlan;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private JobStatus status;

	@Enumerated(EnumType.STRING)
	@Column(length = 20)
	private Outcome outcome;

	@Column(length = 100)
	private String reason;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column
	private String suites;

	@Column(columnDefinition = "text")
	private String stdout;

	@Column(columnDefinition = "text")
	private String stderr;

	@Column(name = "duration_ms")
	private Integer durationMs;

	/** La imagen en la que corrió, si el worker la dijo: {@code sha256:} y 64 hexadecimales. */
	@Column(length = 71)
	private String image;

	@Column(name = "result_hash", length = 64)
	private String resultHash;

	@Column(name = "worker_id", length = 100)
	private String workerId;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "queued_at", nullable = false, updatable = false)
	private Instant queuedAt;

	@Column(name = "started_at")
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	protected GradingJob() {
	}

	/** Un trabajo nuevo en cola, con el pedido ya revisado. */
	public GradingJob(CheckedRequest request, Instant now) {
		this.requester = request.requester();
		this.requestKey = request.requestKey();
		this.requestHash = request.hash();
		this.studentId = request.studentId();
		this.profile = request.profile();
		this.timeoutSeconds = request.timeoutSeconds();
		this.memoryMb = request.memoryMb();
		this.sourceRef = request.sourceRef();
		this.testsRef = request.testsRef();
		this.runPlan = request.runPlanJson();
		this.status = JobStatus.QUEUED;
		this.attempts = 0;
		this.queuedAt = Objects.requireNonNull(now);
	}

	/** Lo tomó un worker; {@code attempt} es la vez que lo toman (1 o 2). */
	public void start(int attempt, Instant now) {
		require(JobStatus.QUEUED, "empezar");
		if (attempt != attempts + 1 || attempt > 2) {
			throw new IllegalStateException("El trabajo " + id + " no se toma por " + attempt + "ª vez.");
		}
		this.status = JobStatus.RUNNING;
		this.attempts = attempt;
		this.startedAt = Objects.requireNonNull(now);
	}

	/** Venció el lease por primera vez: vuelve a la cola. */
	public void requeue() {
		require(JobStatus.RUNNING, "volver a la cola");
		this.status = JobStatus.QUEUED;
		this.startedAt = null;
	}

	/** Termina con el resultado que mandó el worker. */
	public void finish(Outcome outcome, CheckedResult result, String workerId, Instant now) {
		require(JobStatus.RUNNING, "terminar");
		this.status = JobStatus.DONE;
		this.outcome = Objects.requireNonNull(outcome);
		this.reason = result.reason();
		this.suites = SuitesJson.write(result.suites());
		this.stdout = result.stdout();
		this.stderr = result.stderr();
		this.durationMs = Math.toIntExact(result.durationMs());
		this.image = result.image();
		this.resultHash = Objects.requireNonNull(result.hash());
		this.workerId = Objects.requireNonNull(workerId);
		this.finishedAt = Objects.requireNonNull(now);
	}

	/** Lo cierra el monolito sin resultado del worker: {@code REJECTED} con el motivo, sin reintento. */
	public void reject(String reason, Instant now) {
		require(JobStatus.RUNNING, "rechazar");
		this.status = JobStatus.DONE;
		this.outcome = Outcome.REJECTED;
		this.reason = Objects.requireNonNull(reason);
		this.suites = SuitesJson.write(List.of());
		this.finishedAt = Objects.requireNonNull(now);
	}

	/** Venció el lease por segunda vez. */
	public void failInfrastructure(Instant now) {
		require(JobStatus.RUNNING, "fallar");
		this.status = JobStatus.INFRA_FAILED;
		this.finishedAt = Objects.requireNonNull(now);
	}

	public boolean isFinished() {
		return status == JobStatus.DONE || status == JobStatus.INFRA_FAILED;
	}

	/** Lo terminó el worker con exactamente este resultado. */
	public boolean finishedWith(String resultHash) {
		return status == JobStatus.DONE && this.resultHash != null && this.resultHash.equals(resultHash);
	}

	private void require(JobStatus expected, String action) {
		if (status != expected) {
			throw new IllegalStateException("No se puede " + action + " el trabajo " + id + " en " + status + ".");
		}
	}

	public UUID id() {
		return id;
	}

	public UUID organizationId() {
		return organizationId;
	}

	public String requester() {
		return requester;
	}

	public String requestKey() {
		return requestKey;
	}

	public String requestHash() {
		return requestHash;
	}

	public UUID studentId() {
		return studentId;
	}

	public GradingProfile profile() {
		return profile;
	}

	public int timeoutSeconds() {
		return timeoutSeconds;
	}

	public int memoryMb() {
		return memoryMb;
	}

	public String sourceRef() {
		return sourceRef;
	}

	public String testsRef() {
		return testsRef;
	}

	public String runPlan() {
		return runPlan;
	}

	public JobStatus status() {
		return status;
	}

	public Outcome outcome() {
		return outcome;
	}

	public String reason() {
		return reason;
	}

	public List<CheckedSuite> suites() {
		return SuitesJson.read(suites);
	}

	public String stdout() {
		return stdout;
	}

	public String stderr() {
		return stderr;
	}

	public Integer durationMs() {
		return durationMs;
	}

	public String image() {
		return image;
	}

	public String workerId() {
		return workerId;
	}

	public int attempts() {
		return attempts;
	}

	public Instant queuedAt() {
		return queuedAt;
	}

	public Instant startedAt() {
		return startedAt;
	}

	public Instant finishedAt() {
		return finishedAt;
	}
}
