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
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

/** Un asiento del libro de vidas: cuántas se movieron y cuántas quedaron. No se edita ni se borra. */
@Entity
@Immutable
@Table(name = "economy_life_entry")
public class LifeEntry {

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
	private LifeEntryType type;

	@Column(nullable = false, updatable = false)
	private int quantity;

	@Column(name = "lives_after", nullable = false, updatable = false)
	private int livesAfter;

	@Column(name = "reference_id", nullable = false, updatable = false)
	private UUID referenceId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected LifeEntry() {
	}

	public LifeEntry(UUID accountId, LifeEntryType type, int quantity, int livesAfter, UUID referenceId,
			Instant createdAt) {
		if (!type.admits(quantity)) {
			throw new IllegalArgumentException(type + " no admite " + quantity + " vidas");
		}
		if (livesAfter < 0) {
			throw new IllegalArgumentException("Las vidas no quedan negativas");
		}
		this.accountId = Objects.requireNonNull(accountId);
		this.type = type;
		this.quantity = quantity;
		this.livesAfter = livesAfter;
		this.referenceId = Objects.requireNonNull(referenceId);
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	public UUID id() {
		return id;
	}

	public UUID accountId() {
		return accountId;
	}

	public LifeEntryType type() {
		return type;
	}

	public int quantity() {
		return quantity;
	}

	public int livesAfter() {
		return livesAfter;
	}

	public UUID referenceId() {
		return referenceId;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
