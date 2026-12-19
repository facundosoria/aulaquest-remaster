package com.aulaquest.economy.domain;

import java.math.BigDecimal;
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
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

/**
 * Un asiento del libro de monedas: el monto con signo y el saldo que dejó. No se edita ni se borra
 * (además lo frena un trigger de la base, como el viejo:
 * {@code acc-mig/V20261117184244__ledgers_db_immutability.sql:80-94}).
 */
@Entity
@Immutable
@Table(name = "economy_coin_entry")
public class CoinEntry {

	/** Lo que entra en la descripción, en caracteres. */
	public static final int MAX_DESCRIPTION = 100;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 30)
	private CoinEntryType type;

	@Column(nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	@Column(name = "balance_after", nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal balanceAfter;

	@Column(name = "reference_id", nullable = false, updatable = false)
	private UUID referenceId;

	@Column(name = "reversal_of", updatable = false)
	private UUID reversalOf;

	@Column(name = "actor_id", updatable = false)
	private UUID actorId;

	@Column(updatable = false, length = MAX_DESCRIPTION)
	private String description;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected CoinEntry() {
	}

	/**
	 * @param reversalOf solo en una anulación, y ahí obligatorio
	 * @param description hasta 100 caracteres
	 */
	public CoinEntry(UUID accountId, CoinEntryType type, BigDecimal amount, BigDecimal balanceAfter, UUID referenceId,
			UUID reversalOf, UUID actorId, String description, Instant createdAt) {
		if (!type.admits(amount.signum())) {
			throw new IllegalArgumentException(type + " no admite el monto " + amount.toPlainString());
		}
		if ((type == CoinEntryType.REVERSAL) != (reversalOf != null)) {
			throw new IllegalArgumentException("Solo una anulación apunta al asiento que anula, y siempre lo hace");
		}
		if (description != null && description.codePointCount(0, description.length()) > MAX_DESCRIPTION) {
			throw new IllegalArgumentException("La descripción tiene como mucho " + MAX_DESCRIPTION + " caracteres");
		}
		this.accountId = Objects.requireNonNull(accountId);
		this.type = type;
		this.amount = amount;
		this.balanceAfter = Objects.requireNonNull(balanceAfter);
		this.referenceId = Objects.requireNonNull(referenceId);
		this.reversalOf = reversalOf;
		this.actorId = actorId;
		this.description = description;
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	public UUID id() {
		return id;
	}

	public UUID accountId() {
		return accountId;
	}

	public CoinEntryType type() {
		return type;
	}

	public BigDecimal amount() {
		return amount;
	}

	public BigDecimal balanceAfter() {
		return balanceAfter;
	}

	public UUID referenceId() {
		return referenceId;
	}

	public UUID reversalOf() {
		return reversalOf;
	}

	public UUID actorId() {
		return actorId;
	}

	public String description() {
		return description;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
