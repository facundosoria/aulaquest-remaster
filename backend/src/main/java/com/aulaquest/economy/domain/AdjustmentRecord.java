package com.aulaquest.economy.domain;

import java.math.BigDecimal;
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
 * La constancia de un ajuste de liquidación, una por revisión, haya movido algo o no: lo que se pidió, lo que
 * se movió y lo que el intento quedó teniendo pagado. No cambia nunca; {@link Settlement} tampoco.
 */
@Entity
@Immutable
@Table(name = "economy_settlement_adjustment")
public class AdjustmentRecord {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "revision_id", nullable = false, updatable = false)
	private UUID revisionId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(name = "attempt_id", nullable = false, updatable = false)
	private UUID attemptId;

	@Column(nullable = false, updatable = false)
	private boolean passed;

	@Column(name = "target_coins", nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal targetCoins;

	@Column(name = "life_outcome", nullable = false, updatable = false, length = 20)
	private String lifeOutcome;

	@Column(name = "coins_moved", nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal coinsMoved;

	@Column(name = "coins_kept", nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal coinsKept;

	@Column(name = "coin_entry_id", updatable = false)
	private UUID coinEntryId;

	@Column(name = "lives_moved", nullable = false, updatable = false)
	private int livesMoved;

	@Column(name = "life_entry_id", updatable = false)
	private UUID lifeEntryId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected AdjustmentRecord() {
	}

	/**
	 * @param coinEntryId el asiento de monedas, si se movió algo
	 * @param lifeEntryId el asiento de la vida, si se movió
	 */
	public AdjustmentRecord(UUID revisionId, UUID accountId, UUID attemptId, boolean passed, BigDecimal targetCoins,
			String lifeOutcome, BigDecimal coinsMoved, BigDecimal coinsKept, UUID coinEntryId, int livesMoved,
			UUID lifeEntryId, Instant now) {
		this.revisionId = Objects.requireNonNull(revisionId);
		this.accountId = Objects.requireNonNull(accountId);
		this.attemptId = Objects.requireNonNull(attemptId);
		this.passed = passed;
		this.targetCoins = Objects.requireNonNull(targetCoins);
		this.lifeOutcome = Objects.requireNonNull(lifeOutcome);
		this.coinsMoved = Objects.requireNonNull(coinsMoved);
		this.coinsKept = Objects.requireNonNull(coinsKept);
		this.coinEntryId = coinEntryId;
		this.livesMoved = livesMoved;
		this.lifeEntryId = lifeEntryId;
		this.createdAt = Objects.requireNonNull(now);
	}

	/** Si es el mismo pedido sobre la misma cuenta. */
	public boolean sameRequest(UUID account, UUID attempt, boolean nowPassed, BigDecimal target, String outcome) {
		return accountId.equals(account) && attemptId.equals(attempt) && passed == nowPassed
				&& targetCoins.compareTo(target) == 0 && lifeOutcome.equals(outcome);
	}

	public UUID accountId() {
		return accountId;
	}

	public BigDecimal coinsMoved() {
		return coinsMoved;
	}

	public BigDecimal coinsKept() {
		return coinsKept;
	}

	/** -1, 0 o 1. */
	public int livesMoved() {
		return livesMoved;
	}
}
