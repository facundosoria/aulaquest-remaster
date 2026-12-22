package com.aulaquest.ai.domain;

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
import org.hibernate.annotations.TenantId;

/**
 * Los ajustes de IA de una organización: si está prendida y sus topes por día. Una fila por organización; la que
 * no tiene fila tiene la IA apagada. Los techos de la instalación los revisa quien la cambia.
 */
@Entity(name = "AiOrgSettings")
@Table(name = "ai_org_settings")
public class AiOrgSettings {

	/** Los topes de la organización: ninguno negativo. */
	public record Limits(int orgDailyCalls, long orgDailyTokens, BigDecimal orgDailyCostUsd, int userDailyCalls,
			long userDailyTokens, int tutorMessagesPerChallenge) {

		public Limits {
			Objects.requireNonNull(orgDailyCostUsd, "Falta el tope de costo");
			if (orgDailyCalls < 0 || orgDailyTokens < 0 || orgDailyCostUsd.signum() < 0 || userDailyCalls < 0
					|| userDailyTokens < 0 || tutorMessagesPerChallenge < 0) {
				throw new IllegalArgumentException("Un tope no es negativo");
			}
		}

		/** El menor de cada tope: lo que se aplica si la instalación bajó un techo después de guardado. */
		public Limits cappedAt(Limits ceilings) {
			return new Limits(Math.min(orgDailyCalls, ceilings.orgDailyCalls),
					Math.min(orgDailyTokens, ceilings.orgDailyTokens),
					orgDailyCostUsd.min(ceilings.orgDailyCostUsd),
					Math.min(userDailyCalls, ceilings.userDailyCalls),
					Math.min(userDailyTokens, ceilings.userDailyTokens),
					Math.min(tutorMessagesPerChallenge, ceilings.tutorMessagesPerChallenge));
		}
	}

	/**
	 * Los de fábrica ({@code ai/spec.md}, "Topes"): los de una organización sin fila. Los tokens por usuario y día
	 * son una propuesta: 15 mensajes por 3.000 tokens estimados, redondeado.
	 */
	public static final Limits FACTORY = new Limits(2_000, 2_000_000, new BigDecimal("5"), 60, 50_000, 15);

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false)
	private boolean enabled;

	@Column(name = "tutor_enabled", nullable = false)
	private boolean tutorEnabled;

	@Column(name = "org_daily_calls", nullable = false)
	private int orgDailyCalls;

	@Column(name = "org_daily_tokens", nullable = false)
	private long orgDailyTokens;

	@Column(name = "org_daily_cost_usd", nullable = false, precision = 10, scale = 2)
	private BigDecimal orgDailyCostUsd;

	@Column(name = "user_daily_calls", nullable = false)
	private int userDailyCalls;

	@Column(name = "user_daily_tokens", nullable = false)
	private long userDailyTokens;

	@Column(name = "tutor_messages_per_challenge", nullable = false)
	private int tutorMessagesPerChallenge;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected AiOrgSettings() {
	}

	public AiOrgSettings(boolean enabled, boolean tutorEnabled, Limits limits, UUID actor, Instant now) {
		change(enabled, tutorEnabled, limits, actor, now);
	}

	public void change(boolean newEnabled, boolean newTutorEnabled, Limits limits, UUID actor, Instant now) {
		Objects.requireNonNull(limits, "Faltan los topes");
		this.enabled = newEnabled;
		this.tutorEnabled = newTutorEnabled;
		this.orgDailyCalls = limits.orgDailyCalls();
		this.orgDailyTokens = limits.orgDailyTokens();
		this.orgDailyCostUsd = limits.orgDailyCostUsd();
		this.userDailyCalls = limits.userDailyCalls();
		this.userDailyTokens = limits.userDailyTokens();
		this.tutorMessagesPerChallenge = limits.tutorMessagesPerChallenge();
		this.updatedBy = Objects.requireNonNull(actor);
		this.updatedAt = Objects.requireNonNull(now);
	}

	public boolean enabled() {
		return enabled;
	}

	public boolean tutorEnabled() {
		return tutorEnabled;
	}

	public Limits limits() {
		return new Limits(orgDailyCalls, orgDailyTokens, orgDailyCostUsd, userDailyCalls, userDailyTokens,
				tutorMessagesPerChallenge);
	}
}
