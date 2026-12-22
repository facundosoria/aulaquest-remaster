package com.aulaquest.economy.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

/**
 * La constancia de que un intento de recuperación ya pasó por {@code ChallengeStakes.recoverLife}, una sola vez por
 * intento: queda aunque no haya sumado la vida (el alumno estaba en el máximo). Lleva el asiento
 * {@code RECOVERY_CREDIT} que dejó, si dejó uno, y las vidas con que quedó la cuenta. No cambia nunca.
 */
@Entity
@Immutable
@Table(name = "economy_life_recovery")
public class LifeRecoveryRecord {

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

	@Column(name = "life_entry_id", updatable = false)
	private UUID lifeEntryId;

	@Column(name = "lives_after", nullable = false, updatable = false)
	private int livesAfter;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected LifeRecoveryRecord() {
	}

	/**
	 * @param lifeEntryId el asiento {@code RECOVERY_CREDIT}, o {@code null} si el alumno estaba en el máximo
	 * @param livesAfter las vidas de la cuenta después de recuperar (o las que tenía, si no sumó)
	 */
	public LifeRecoveryRecord(UUID accountId, UUID attemptId, UUID lifeEntryId, int livesAfter, Instant now) {
		if (livesAfter < 0) {
			throw new IllegalArgumentException("Las vidas no son negativas: " + livesAfter);
		}
		this.accountId = Objects.requireNonNull(accountId);
		this.attemptId = Objects.requireNonNull(attemptId);
		this.lifeEntryId = lifeEntryId;
		this.livesAfter = livesAfter;
		this.createdAt = Objects.requireNonNull(now);
	}

	public UUID accountId() {
		return accountId;
	}

	public UUID lifeEntryId() {
		return lifeEntryId;
	}

	public int livesAfter() {
		return livesAfter;
	}
}
