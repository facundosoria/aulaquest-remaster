package com.aulaquest.grading.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.grading.domain.rules.Lease;
import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

/**
 * La entrada de un trabajo en la cola de toda la instalación. La toma un worker con un lease que vence; si vence,
 * vuelve a la cola una vez. Al terminar el trabajo queda {@code CLOSED}: no cuenta en los cupos y, si lo cerró un
 * resultado, guarda el hash del lease para responder igual al mismo resultado mandado otra vez.
 *
 * <p>Su id es el del trabajo, que pone quien la crea: es {@link Persistable} para que guardarla siempre inserte y
 * nunca haga {@code merge} sobre una fila que ya existe ({@code idempotencia-con-huecos}, {@code docs/fallos.md}).
 */
@Entity
@GlobalEntity("La cola es de toda la instalación: el worker reparte entre organizaciones y no tiene organización.")
@Table(name = "grading_queue_entry")
public class QueueEntry implements Persistable<UUID> {

	@Id
	@Column(name = "job_id", nullable = false, updatable = false)
	private UUID jobId;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "student_id", updatable = false)
	private UUID studentId;

	@Convert(converter = ProfileConverter.class)
	@Column(nullable = false, updatable = false, length = 40)
	private GradingProfile profile;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private EntryStatus status;

	@Column(name = "queued_at", nullable = false, updatable = false)
	private Instant queuedAt;

	@Column(name = "lease_hash", length = 64)
	private String leaseHash;

	@Column(name = "lease_expires_at")
	private Instant leaseExpiresAt;

	@Column(name = "worker_id", length = 100)
	private String workerId;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "closed_at")
	private Instant closedAt;

	@Transient
	private boolean isNew;

	protected QueueEntry() {
	}

	/** La entrada del trabajo recién encolado. */
	public QueueEntry(UUID jobId, UUID organizationId, UUID studentId, GradingProfile profile, Instant queuedAt) {
		this.jobId = Objects.requireNonNull(jobId);
		this.organizationId = Objects.requireNonNull(organizationId);
		this.studentId = studentId;
		this.profile = Objects.requireNonNull(profile);
		this.queuedAt = Objects.requireNonNull(queuedAt);
		this.status = EntryStatus.QUEUED;
		this.attempts = 0;
		this.isNew = true;
	}

	/**
	 * La toma un worker. Devuelve la vez que la toman (1 o 2): se toma como mucho dos veces, porque la segunda vez
	 * que vence ya no vuelve a la cola.
	 */
	public int take(Lease lease, String workerId) {
		require(EntryStatus.QUEUED, "tomar");
		if (attempts >= 2) {
			throw new IllegalStateException("La entrada " + jobId + " ya se tomó dos veces.");
		}
		this.status = EntryStatus.RUNNING;
		this.leaseHash = Objects.requireNonNull(lease.hash());
		this.leaseExpiresAt = Objects.requireNonNull(lease.expiresAt());
		this.workerId = Objects.requireNonNull(workerId);
		this.attempts++;
		return attempts;
	}

	/**
	 * El lease venció. La primera vez vuelve a la cola, sin lease (el resultado con el lease viejo ya no se reconoce)
	 * y devuelve {@code true}; la segunda queda cerrada, también sin lease, y devuelve {@code false}.
	 */
	public boolean expire(Instant now) {
		if (!isExpired(now)) {
			throw new IllegalStateException("El lease de la entrada " + jobId + " no venció.");
		}
		this.leaseHash = null;
		this.leaseExpiresAt = null;
		if (attempts < 2) {
			this.status = EntryStatus.QUEUED;
			this.workerId = null;
			return true;
		}
		this.status = EntryStatus.CLOSED;
		this.closedAt = now;
		return false;
	}

	/** El trabajo terminó con este lease (un resultado o un archivo demasiado grande): lo guarda para reconocerlo. */
	public void close(Instant now) {
		require(EntryStatus.RUNNING, "cerrar");
		this.status = EntryStatus.CLOSED;
		this.leaseExpiresAt = null;
		this.closedAt = Objects.requireNonNull(now);
	}

	/** Tomada y con el lease vencido a esta hora: el vencimiento es el primer instante en que ya no vale. */
	public boolean isExpired(Instant now) {
		return status == EntryStatus.RUNNING && !now.isBefore(leaseExpiresAt);
	}

	/** El lease presentado es el de esta entrada tomada y todavía vale. */
	public boolean holdsActiveLease(String presentedHash, Instant now) {
		return status == EntryStatus.RUNNING && now.isBefore(leaseExpiresAt) && Lease.sameHash(presentedHash, leaseHash);
	}

	/** El lease presentado es el con el que se cerró la entrada. */
	public boolean closedWithLease(String presentedHash) {
		return status == EntryStatus.CLOSED && Lease.sameHash(presentedHash, leaseHash);
	}

	private void require(EntryStatus expected, String action) {
		if (status != expected) {
			throw new IllegalStateException("No se puede " + action + " la entrada " + jobId + " en " + status + ".");
		}
	}

	@PostLoad
	@PostPersist
	void markStored() {
		this.isNew = false;
	}

	@Override
	public UUID getId() {
		return jobId;
	}

	@Override
	public boolean isNew() {
		return isNew;
	}

	public UUID jobId() {
		return jobId;
	}

	public UUID organizationId() {
		return organizationId;
	}

	public UUID studentId() {
		return studentId;
	}

	public GradingProfile profile() {
		return profile;
	}

	public EntryStatus status() {
		return status;
	}

	public Instant queuedAt() {
		return queuedAt;
	}

	public Instant leaseExpiresAt() {
		return leaseExpiresAt;
	}

	public String workerId() {
		return workerId;
	}

	public int attempts() {
		return attempts;
	}
}
