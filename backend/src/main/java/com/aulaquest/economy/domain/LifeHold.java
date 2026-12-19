package com.aulaquest.economy.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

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
 * Una vida en juego en un intento de un desafío: una por intento. Mientras está pendiente la vida
 * sigue siendo del alumno; se cumple (se pierde, con su asiento) o se libera, una sola vez.
 */
@Entity
@Table(name = "economy_life_hold")
public class LifeHold {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(name = "attempt_id", nullable = false, updatable = false)
	private UUID attemptId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private HoldStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "release_reason", length = 20)
	private HoldReleaseReason releaseReason;

	@Column(name = "entry_id")
	private UUID entryId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "resolved_at")
	private Instant resolvedAt;

	protected LifeHold() {
	}

	public LifeHold(UUID accountId, UUID attemptId, Instant now) {
		this.accountId = Objects.requireNonNull(accountId);
		this.attemptId = Objects.requireNonNull(attemptId);
		this.status = HoldStatus.PENDING;
		this.createdAt = Objects.requireNonNull(now);
	}

	/** La vida se perdió: {@code entry} es su {@code CHALLENGE_DEBIT}. */
	public void commit(UUID entry, Instant now) {
		requirePending();
		status = HoldStatus.COMMITTED;
		entryId = Objects.requireNonNull(entry);
		resolvedAt = now;
	}

	public void release(HoldReleaseReason reason, Instant now) {
		requirePending();
		status = HoldStatus.RELEASED;
		releaseReason = Objects.requireNonNull(reason);
		resolvedAt = now;
	}

	public boolean isPending() {
		return status == HoldStatus.PENDING;
	}

	private void requirePending() {
		if (!isPending()) {
			throw new IllegalStateException("La reserva ya se resolvió (" + status + ")");
		}
	}

	public UUID id() {
		return id;
	}

	public UUID accountId() {
		return accountId;
	}

	public UUID attemptId() {
		return attemptId;
	}

	public HoldStatus status() {
		return status;
	}

	public HoldReleaseReason releaseReason() {
		return releaseReason;
	}

	public UUID entryId() {
		return entryId;
	}
}
