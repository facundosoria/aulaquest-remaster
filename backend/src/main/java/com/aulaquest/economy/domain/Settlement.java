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
 * La liquidación de un intento de un desafío, una sola vez: queda aunque no haya movido nada
 * (desaprobado sin vida en juego, aprobado sin premio o con el saldo ya en el máximo). Lleva el asiento
 * que dejó, si dejó uno. No cambia nunca.
 */
@Entity
@Immutable
@Table(name = "economy_settlement")
public class Settlement {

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

	@Column(nullable = false, updatable = false)
	private boolean passed;

	@Column(name = "coin_entry_id", updatable = false)
	private UUID coinEntryId;

	@Column(name = "life_entry_id", updatable = false)
	private UUID lifeEntryId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Settlement() {
	}

	/**
	 * @param coinEntryId el premio, si hubo asiento; solo aprobado
	 * @param lifeEntryId la vida perdida, si había una en juego; solo desaprobado
	 */
	public Settlement(UUID accountId, UUID attemptId, boolean passed, UUID coinEntryId, UUID lifeEntryId, Instant now) {
		if (passed ? lifeEntryId != null : coinEntryId != null) {
			throw new IllegalArgumentException("Aprobado no pierde vidas y desaprobado no cobra premio");
		}
		this.accountId = Objects.requireNonNull(accountId);
		this.attemptId = Objects.requireNonNull(attemptId);
		this.passed = passed;
		this.coinEntryId = coinEntryId;
		this.lifeEntryId = lifeEntryId;
		this.createdAt = Objects.requireNonNull(now);
	}

	public UUID accountId() {
		return accountId;
	}

	public UUID coinEntryId() {
		return coinEntryId;
	}

	public UUID lifeEntryId() {
		return lifeEntryId;
	}
}
