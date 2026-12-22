package com.aulaquest.practical.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.practical.domain.rules.GitNames;
import com.aulaquest.practical.domain.rules.RepoName;
import com.aulaquest.practical.domain.rules.SaveWindow;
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
 * El espacio de trabajo de un intento: su repositorio y el último commit que anotó el monolito. Nace
 * {@code PENDING} (sin llamar a GitHub), pasa a {@code PROVISIONING} mientras se crea el repositorio y queda
 * {@code READY}. Se cambia con la fila bloqueada.
 */
@Entity
@Table(name = "practical_workspace")
public class Workspace {

	/** Un espacio por intento. */
	public static final String ATTEMPT_CONSTRAINT = "practical_workspace_attempt_key";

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

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private WorkspaceStatus status;

	@Column(name = "repo_owner", nullable = false, updatable = false, length = 39)
	private String repoOwner;

	@Column(name = "repo_name", nullable = false, updatable = false, length = 100)
	private String repoName;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "head_sha", length = 40)
	private String headSha;

	@Column(name = "provisioning_started_at")
	private Instant provisioningStartedAt;

	@Column(name = "save_window_start")
	private Instant saveWindowStart;

	@Column(name = "save_count", nullable = false)
	private int saveCount;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Workspace() {
	}

	/** El espacio de un intento, con el nombre de su repositorio ({@link RepoName}) en la cuenta conectada. */
	public Workspace(UUID attemptId, UUID challengeId, UUID cohortId, UUID studentId, String repoOwner, Instant now) {
		if (!GitNames.isAccount(repoOwner)) {
			throw new IllegalArgumentException("La cuenta no tiene la forma de una cuenta de GitHub.");
		}
		this.attemptId = Objects.requireNonNull(attemptId);
		this.challengeId = Objects.requireNonNull(challengeId);
		this.cohortId = Objects.requireNonNull(cohortId);
		this.studentId = Objects.requireNonNull(studentId);
		this.repoOwner = repoOwner;
		this.repoName = RepoName.of(attemptId);
		this.status = WorkspaceStatus.PENDING;
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	public void startProvisioning(Instant now) {
		require(WorkspaceStatus.PENDING, "empezar a crear");
		this.status = WorkspaceStatus.PROVISIONING;
		this.provisioningStartedAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/** El repositorio quedó creado con su commit inicial. */
	public void ready(String headSha, Instant now) {
		require(WorkspaceStatus.PROVISIONING, "dar por listo");
		this.status = WorkspaceStatus.READY;
		head(headSha, now);
	}

	/** Un guardado dejó un commit nuevo. */
	public void advance(String headSha, Instant now) {
		require(WorkspaceStatus.READY, "guardar en");
		head(headSha, now);
	}

	/** Cuenta un guardado contra el cupo por hora ({@link SaveWindow}); uno rechazado no cambia nada. */
	public SaveWindow.Decision registerSave(Instant now) {
		require(WorkspaceStatus.READY, "guardar en");
		SaveWindow.Decision decision = SaveWindow.next(saveWindowStart, saveCount, now);
		if (decision.allowed()) {
			this.saveWindowStart = decision.windowStart();
			this.saveCount = decision.count();
			this.updatedAt = now;
		}
		return decision;
	}

	private void head(String sha, Instant now) {
		if (!GitNames.isCommitSha(sha)) {
			throw new IllegalArgumentException("Un commit son 40 hexadecimales en minúscula.");
		}
		this.headSha = sha;
		this.updatedAt = Objects.requireNonNull(now);
	}

	private void require(WorkspaceStatus expected, String action) {
		if (status != expected) {
			throw new IllegalStateException("No se puede " + action + " el espacio " + id + " en " + status + ".");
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

	public UUID cohortId() {
		return cohortId;
	}

	public UUID studentId() {
		return studentId;
	}

	public WorkspaceStatus status() {
		return status;
	}

	public String repoOwner() {
		return repoOwner;
	}

	public String repoName() {
		return repoName;
	}

	public String headSha() {
		return headSha;
	}

	public Instant provisioningStartedAt() {
		return provisioningStartedAt;
	}

	public int saveCount() {
		return saveCount;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
