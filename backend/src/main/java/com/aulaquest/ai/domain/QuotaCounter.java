package com.aulaquest.ai.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.ai.domain.rules.Quota;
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
 * Lo gastado y lo reservado en un día (UTC) por una organización o por un usuario. Se cambia con la fila
 * bloqueada ({@code QuotaCounters}); la aritmética es de {@link Quota}.
 */
@Entity(name = "AiQuotaCounter")
@Table(name = "ai_quota_counter")
public class QuotaCounter {

	public enum Scope {
		ORG, USER
	}

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false, updatable = false)
	private LocalDate day;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private Scope scope;

	/** La cuenta, solo en un contador de usuario. */
	@Column(name = "account_id", updatable = false)
	private UUID accountId;

	@Column(nullable = false)
	private int calls;

	@Column(nullable = false)
	private long tokens;

	@Column(name = "cost_usd", nullable = false, precision = 12, scale = 6)
	private BigDecimal costUsd;

	@Column(name = "reserved_calls", nullable = false)
	private int reservedCalls;

	@Column(name = "reserved_tokens", nullable = false)
	private long reservedTokens;

	@Column(name = "reserved_cost_usd", nullable = false, precision = 12, scale = 6)
	private BigDecimal reservedCostUsd;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected QuotaCounter() {
	}

	private QuotaCounter(LocalDate day, Scope scope, UUID accountId, Instant now) {
		this.day = Objects.requireNonNull(day);
		this.scope = scope;
		this.accountId = accountId;
		apply(new Quota.Counter(Quota.Amount.ZERO, Quota.Amount.ZERO), now);
	}

	public static QuotaCounter ofOrganization(LocalDate day, Instant now) {
		return new QuotaCounter(day, Scope.ORG, null, now);
	}

	public static QuotaCounter ofUser(LocalDate day, UUID accountId, Instant now) {
		return new QuotaCounter(day, Scope.USER, Objects.requireNonNull(accountId, "Falta la cuenta"), now);
	}

	/** @return {@code false}, sin cambiar nada, si el pedido pasaría un tope */
	public boolean reserve(Quota.Amount request, Quota.Limits limits, Instant now) {
		Optional<Quota.Counter> reserved = Quota.reserve(counter(), request, limits);
		reserved.ifPresent(counter -> apply(counter, now));
		return reserved.isPresent();
	}

	public void settle(Quota.Amount reservation, Quota.Amount actual, Instant now) {
		apply(Quota.settle(counter(), reservation, actual), now);
	}

	public void release(Quota.Amount reservation, Instant now) {
		apply(Quota.release(counter(), reservation), now);
	}

	public Quota.Counter counter() {
		return new Quota.Counter(new Quota.Amount(calls, tokens, costUsd),
				new Quota.Amount(reservedCalls, reservedTokens, reservedCostUsd));
	}

	public LocalDate day() {
		return day;
	}

	public Scope scope() {
		return scope;
	}

	public UUID accountId() {
		return accountId;
	}

	private void apply(Quota.Counter counter, Instant now) {
		this.calls = counter.spent().calls();
		this.tokens = counter.spent().tokens();
		this.costUsd = counter.spent().cost();
		this.reservedCalls = counter.reserved().calls();
		this.reservedTokens = counter.reserved().tokens();
		this.reservedCostUsd = counter.reserved().cost();
		this.updatedAt = Objects.requireNonNull(now);
	}
}
