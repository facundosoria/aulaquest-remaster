package com.aulaquest.practical.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.practical.domain.rules.ContentVersion;
import com.aulaquest.practical.domain.rules.SourceRef;
import com.aulaquest.practical.domain.rules.SourceRef.ReferenceKey;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/**
 * Una prueba de la solución para una versión del contenido ({@code grading-confianza/plan.md}, "practical: prueba de la
 * solución"). Nace en cola, con su primer trabajo por encolar; avanza por trabajos (falló la máquina) y vueltas, y se
 * cierra una sola vez. Qué decide cada corrida lo dicen las reglas ({@code ReferenceVerdict}), no esta clase. Se cambia
 * con la fila bloqueada.
 *
 * <p>Su id lo pone ella, porque la clave de sus trabajos lo lleva: es {@link Persistable} para que guardarla la primera
 * vez inserte.
 */
@Entity
@Table(name = "practical_reference_run")
public class ReferenceRun implements Persistable<UUID> {

	/** Una sola en cola por desafío. */
	public static final String QUEUED_CONSTRAINT = "practical_reference_run_queued_key";

	/** Lo que dijo una corrida de una suite. */
	public record SuiteRun(String suiteId, int passedTests, int totalTests, String reason) {
	}

	@Id
	@Column(nullable = false, updatable = false)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private ReferenceRunPurpose purpose;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ReferenceRunStatus status;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "main_sha", nullable = false, updatable = false, length = 40)
	private String mainSha;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "tests_sha", nullable = false, updatable = false, length = 40)
	private String testsSha;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "plan_hash", nullable = false, updatable = false, length = 64)
	private String planHash;

	@Column(nullable = false)
	private int round;

	@Column(name = "job_count", nullable = false)
	private int jobCount;

	@Column(name = "request_key", nullable = false, length = 100)
	private String requestKey;

	@Column(name = "next_job_at")
	private Instant nextJobAt;

	@Column(name = "run_key", length = 100)
	private String runKey;

	@Column(length = 71)
	private String image;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "suite_counts")
	private String suiteCounts;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column
	private String suites;

	@Enumerated(EnumType.STRING)
	@Column(length = 20)
	private Outcome outcome;

	@Column(length = 100)
	private String reason;

	@Column(name = "requested_by", updatable = false)
	private UUID requestedBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "run_started_at")
	private Instant runStartedAt;

	@Column(name = "run_finished_at")
	private Instant runFinishedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	@Transient
	private boolean isNew;

	protected ReferenceRun() {
	}

	private ReferenceRun(UUID challengeId, ReferenceRunPurpose purpose, ContentVersion version, UUID requestedBy,
			Instant jobAt, Instant now) {
		this.id = UUID.randomUUID();
		this.challengeId = Objects.requireNonNull(challengeId);
		this.purpose = purpose;
		this.status = ReferenceRunStatus.QUEUED;
		this.mainSha = version.mainSha();
		this.testsSha = version.testsSha();
		this.planHash = version.planHash();
		this.requestedBy = requestedBy;
		this.createdAt = Objects.requireNonNull(now);
		job(1, 1, jobAt);
		this.isNew = true;
	}

	/** La que pide un docente para publicar. Su primer trabajo se puede encolar ya. */
	public static ReferenceRun publish(UUID challengeId, ContentVersion version, UUID requestedBy, Instant now) {
		return new ReferenceRun(challengeId, ReferenceRunPurpose.PUBLISH, version, Objects.requireNonNull(requestedBy),
				now, now);
	}

	/**
	 * Un control.
	 *
	 * @param requestedBy quién lo pidió; {@code null} si lo pide el sistema
	 * @param jobAt       desde cuándo se puede encolar
	 */
	public static ReferenceRun control(UUID challengeId, ContentVersion version, UUID requestedBy, Instant jobAt,
			Instant now) {
		return new ReferenceRun(challengeId, ReferenceRunPurpose.CONTROL, version, requestedBy, jobAt, now);
	}

	/** El trabajo vigente ya está en la cola de {@code grading}. */
	public void enqueued() {
		require("encolar");
		if (nextJobAt == null) {
			throw new IllegalStateException("La prueba " + id + " ya encoló su trabajo.");
		}
		this.nextJobAt = null;
	}

	/**
	 * Anota lo que dijo la corrida del trabajo vigente, pisando la de un trabajo anterior: las cantidades, la imagen y las
	 * horas son siempre las del mismo trabajo. Una falla de la máquina no se anota.
	 *
	 * @param key        la clave del trabajo que terminó
	 * @param counts     cuántas pruebas hubo en cada suite; vacío si no aprobó
	 * @param startedAt  cuando el worker tomó ese trabajo, con la hora del servidor
	 * @param finishedAt cuando terminó ese trabajo, ídem
	 * @return falso si ese trabajo ya estaba anotado con lo mismo: es un aviso repetido y no hay nada que hacer
	 * @throws IllegalStateException    si la clave no es la del trabajo vigente, o ya estaba anotado con otra cosa
	 * @throws IllegalArgumentException si el fin es anterior al comienzo
	 */
	public boolean ran(String key, Outcome outcome, String image, List<SuiteRun> runSuites, Map<String, Integer> counts,
			Instant startedAt, Instant finishedAt) {
		requireEnqueued("anotar la corrida de");
		requireCurrent(key);
		if (finishedAt.isBefore(startedAt)) {
			throw new IllegalArgumentException("Una corrida no termina antes de empezar.");
		}
		// Como los guarda la base: si no, el mismo aviso después de releer parecería otro.
		Instant started = startedAt.truncatedTo(ChronoUnit.MICROS);
		Instant finished = finishedAt.truncatedTo(ChronoUnit.MICROS);
		if (key.equals(runKey)) {
			if (this.outcome == outcome && Objects.equals(this.image, image) && suites().equals(runSuites)
					&& suiteCounts().equals(counts) && runStartedAt.equals(started) && runFinishedAt.equals(finished)) {
				return false;
			}
			throw new IllegalStateException("El trabajo " + key + " ya está anotado con otro contenido.");
		}
		this.runKey = key;
		this.outcome = Objects.requireNonNull(outcome);
		this.image = image;
		this.suites = ReferenceRunJson.suites(runSuites);
		this.suiteCounts = ReferenceRunJson.counts(counts);
		this.runStartedAt = started;
		this.runFinishedAt = finished;
		return true;
	}

	/** El trabajo {@code failedKey} falló por la máquina: otro de la misma vuelta, hasta 3. */
	public void nextJob(String failedKey, Instant jobAt) {
		requireEnqueued("dar otro trabajo a");
		requireCurrent(failedKey);
		if (failedKey.equals(runKey)) {
			throw new IllegalStateException("El trabajo " + failedKey + " ya anotó su corrida: no falló la máquina.");
		}
		if (jobCount >= SourceRef.MAX_JOBS) {
			throw new IllegalStateException("La prueba " + id + " no tiene más trabajos en esta vuelta.");
		}
		job(round, jobCount + 1, jobAt);
	}

	/** La vuelta siguiente, desde su primer trabajo, si esta ya corrió: hasta 3 para publicar y 2 en un control. */
	public void nextRound(Instant jobAt) {
		requireRun("dar otra vuelta a");
		if (round >= purpose.maxRounds()) {
			throw new IllegalStateException("La prueba " + id + " no tiene más vueltas.");
		}
		job(round + 1, 1, jobAt);
	}

	/** La solución aprobó, con la corrida del trabajo vigente; para publicar, no antes de la segunda vuelta. */
	public void pass(Instant now) {
		requireRun("aprobar");
		if (outcome != Outcome.COMPLETED || image == null || suiteCounts == null) {
			throw new IllegalStateException("La prueba " + id + " no tiene una corrida aprobada.");
		}
		if (purpose == ReferenceRunPurpose.PUBLISH && round < 2) {
			throw new IllegalStateException("Para publicar la solución corre dos veces.");
		}
		close(ReferenceRunStatus.PASSED, null, now);
	}

	/** La solución no aprobó, según la corrida del trabajo vigente. */
	public void notPass(String reason, Instant now) {
		requireRun("desaprobar");
		close(ReferenceRunStatus.NOT_PASSED, Objects.requireNonNull(reason), now);
	}

	/** No se pudo correr. */
	public void fail(String reason, Instant now) {
		require("dar por fallida");
		close(ReferenceRunStatus.FAILED, Objects.requireNonNull(reason), now);
	}

	public void supersede(Instant now) {
		require("reemplazar");
		close(ReferenceRunStatus.SUPERSEDED, null, now);
	}

	private void close(ReferenceRunStatus end, String why, Instant now) {
		this.finishedAt = Objects.requireNonNull(now);
		this.status = end;
		this.reason = why;
		this.nextJobAt = null;
	}

	private void job(int nextRound, int job, Instant jobAt) {
		this.requestKey = new ReferenceKey(id, nextRound, job).format();
		this.round = nextRound;
		this.jobCount = job;
		this.nextJobAt = Objects.requireNonNull(jobAt);
	}

	private void require(String action) {
		if (status != ReferenceRunStatus.QUEUED) {
			throw new IllegalStateException("No se puede " + action + " la prueba " + id + " en " + status + ".");
		}
	}

	/** Lo que necesita un trabajo ya encolado. */
	private void requireEnqueued(String action) {
		require(action);
		if (nextJobAt != null) {
			throw new IllegalStateException("No se puede " + action + " la prueba " + id + " sin su trabajo encolado.");
		}
	}

	private void requireCurrent(String key) {
		if (!requestKey.equals(key)) {
			throw new IllegalStateException("La clave " + key + " no es la del trabajo vigente de la prueba " + id + ".");
		}
	}

	/** Lo que decide algo: que el trabajo vigente haya corrido. */
	private void requireRun(String action) {
		requireEnqueued(action);
		if (!requestKey.equals(runKey)) {
			throw new IllegalStateException("No se puede " + action + " la prueba " + id + " sin la corrida vigente.");
		}
	}

	@PostLoad
	@PostPersist
	void markStored() {
		this.isNew = false;
	}

	@Override
	public UUID getId() {
		return id;
	}

	@Override
	public boolean isNew() {
		return isNew;
	}

	public UUID id() {
		return id;
	}

	public UUID challengeId() {
		return challengeId;
	}

	public ReferenceRunPurpose purpose() {
		return purpose;
	}

	public ReferenceRunStatus status() {
		return status;
	}

	public ContentVersion version() {
		return new ContentVersion(mainSha, testsSha, planHash);
	}

	public int round() {
		return round;
	}

	public int jobCount() {
		return jobCount;
	}

	/** La clave del trabajo vigente. */
	public String requestKey() {
		return requestKey;
	}

	/** Desde cuándo encolar el trabajo vigente; {@code null} si ya está encolado o la prueba terminó. */
	public Instant nextJobAt() {
		return nextJobAt;
	}

	/** La clave del trabajo cuya corrida está anotada; {@code null} si ninguna. */
	public String runKey() {
		return runKey;
	}

	public String image() {
		return image;
	}

	public Map<String, Integer> suiteCounts() {
		return ReferenceRunJson.counts(suiteCounts);
	}

	public List<SuiteRun> suites() {
		return ReferenceRunJson.suites(suites);
	}

	public Outcome outcome() {
		return outcome;
	}

	public String reason() {
		return reason;
	}

	public UUID requestedBy() {
		return requestedBy;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant runStartedAt() {
		return runStartedAt;
	}

	public Instant runFinishedAt() {
		return runFinishedAt;
	}

	public Instant finishedAt() {
		return finishedAt;
	}
}
