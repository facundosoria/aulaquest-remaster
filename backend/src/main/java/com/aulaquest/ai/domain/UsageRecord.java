package com.aulaquest.ai.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.ai.domain.rules.FailureKind;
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
 * El consumo de un pedido: quién, cuánto y cómo terminó. No tiene dónde guardar el texto del pedido ni de la
 * respuesta. No cambia después de guardado. El día es el de {@code createdAt} en UTC.
 */
@Entity(name = "AiUsage")
@Table(name = "ai_usage")
public class UsageRecord {

	public static final int MAX_PROVIDER = 40;
	public static final int MAX_MODEL = 100;

	public enum Outcome {
		OK, FAILED, UNAVAILABLE
	}

	/** Lo que se sabe de un pedido terminado. {@code failure} y {@code model} pueden ser {@code null}. */
	public record Entry(String function, UUID accountId, Outcome outcome, FailureKind failure, int attempts,
			int inputTokens, int outputTokens, BigDecimal costUsd, long latencyMs, String provider, String model) {
	}

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false, updatable = false)
	private LocalDate day;

	@Column(name = "function", nullable = false, updatable = false, length = 40)
	private String aiFunction;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private Outcome outcome;

	@Enumerated(EnumType.STRING)
	@Column(updatable = false, length = 20)
	private FailureKind failure;

	@Column(nullable = false, updatable = false)
	private int attempts;

	@Column(name = "input_tokens", nullable = false, updatable = false)
	private int inputTokens;

	@Column(name = "output_tokens", nullable = false, updatable = false)
	private int outputTokens;

	@Column(name = "cost_usd", nullable = false, updatable = false, precision = 12, scale = 6)
	private BigDecimal costUsd;

	@Column(name = "latency_ms", nullable = false, updatable = false)
	private long latencyMs;

	@Column(nullable = false, updatable = false, length = MAX_PROVIDER)
	private String provider;

	@Column(updatable = false, length = MAX_MODEL)
	private String model;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected UsageRecord() {
	}

	public UsageRecord(Entry entry, Instant now) {
		Objects.requireNonNull(entry);
		if (entry.outcome() == Outcome.OK && entry.failure() != null) {
			throw new IllegalArgumentException("Un pedido que anduvo no tiene falla");
		}
		this.createdAt = Objects.requireNonNull(now);
		this.day = LocalDate.ofInstant(now, ZoneOffset.UTC);
		this.aiFunction = Objects.requireNonNull(entry.function());
		this.accountId = Objects.requireNonNull(entry.accountId());
		this.outcome = Objects.requireNonNull(entry.outcome());
		this.failure = entry.failure();
		this.attempts = entry.attempts();
		this.inputTokens = entry.inputTokens();
		this.outputTokens = entry.outputTokens();
		this.costUsd = Objects.requireNonNull(entry.costUsd());
		this.latencyMs = entry.latencyMs();
		this.provider = cut(Objects.requireNonNull(entry.provider()), MAX_PROVIDER);
		this.model = entry.model() == null ? null : cut(entry.model(), MAX_MODEL);
	}

	private static String cut(String value, int max) {
		return value.codePointCount(0, value.length()) <= max
				? value
				: value.substring(0, value.offsetByCodePoints(0, max));
	}

	public UUID id() {
		return id;
	}

	public LocalDate day() {
		return day;
	}

	public String provider() {
		return provider;
	}

	public String model() {
		return model;
	}
}
